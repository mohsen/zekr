/*
 *               In the name of Allah
 * This file is part of The Zekr Project. Use is subject to
 * license terms.
 */
package net.sf.zekr.engine.audio;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import javafx.application.Platform;
import javafx.scene.media.Media;
import javafx.scene.media.MediaException;
import javafx.scene.media.MediaPlayer;
import javafx.util.Duration;
import javazoom.jlgui.basicplayer.BasicPlayerEvent;
import javazoom.jlgui.basicplayer.BasicPlayerListener;
import net.sf.zekr.common.config.ApplicationConfig;
import net.sf.zekr.engine.log.Logger;

import org.apache.commons.configuration.PropertiesConfiguration;

/**
 * A {@link PlayerController} backed by JavaFX {@link MediaPlayer}. It supports MP3, AAC/M4A, WAV and AIFF, has
 * accurate seeking and does not depend on Java Sound SPI decoders.
 * <p/>
 * Threading model:
 * <ul>
 * <li>Public methods are called from the SWT UI thread (or from the event thread, for pre-fetching). They only
 * wait briefly for the JavaFX thread and never for the event thread, so no deadlock with SWT is possible.</li>
 * <li>JavaFX callbacks run on the JavaFX application thread and only update fields or queue events.</li>
 * <li>{@link BasicPlayerListener} callbacks are delivered on a single dedicated event thread, as {@link
 * javazoom.jlgui.basicplayer.BasicPlayer} did with its own player thread. Listeners may block there (e.g.
 * <code>Display.syncExec</code>, network pre-fetch or the interval sleep between ayas).</li>
 * </ul>
 * Online audio arrives as an {@link InputStream} (see {@link AudioCacheManager}), so it is spooled to a temporary
 * file before being handed to JavaFX. Aya clips are small, and this lets the player seek in online audio too.
 */
public class JavaFxPlayerController extends AbstractPlayerController {
   private static final Logger logger = Logger.getLogger(JavaFxPlayerController.class);

   private static final long FX_CALL_TIMEOUT_SEC = 10;
   private static final long READY_TIMEOUT_SEC = 20;
   private static final long PROGRESS_PERIOD_MS = 200;
   private static final double MIN_RATE = 0.5;
   private static final double MAX_RATE = 2.0;
   private static final Set<String> SUPPORTED_EXTENSIONS = Set.of("mp3", "m4a", "aac", "wav", "aif", "aiff");

   private static boolean fxStarted;

   /**
    * Starts the JavaFX runtime once per JVM. Throws if JavaFX is not available on this platform.
    */
   public static synchronized void startFx() throws Exception {
      if (fxStarted) {
         return;
      }
      CountDownLatch latch = new CountDownLatch(1);
      try {
         Platform.startup(latch::countDown);
      } catch (IllegalStateException alreadyStarted) {
         latch.countDown();
      }
      if (!latch.await(FX_CALL_TIMEOUT_SEC, TimeUnit.SECONDS)) {
         throw new IllegalStateException("JavaFX runtime did not start in time.");
      }
      Platform.setImplicitExit(false); // no JavaFX windows: never exit the toolkit on its own
      fxStarted = true;
   }

   /** An opened (ready to play) audio item. */
   private final class Prepared {
      final PlayableObject key;
      /** original (encoded) audio; kept to rebuild the item when speed changes */
      final File source;
      final boolean sourceTemporary;
      /** whether this item deletes {@link #source} on dispose (ownership can move to a rebuilt item) */
      volatile boolean ownsSource = true;
      /** file actually played: {@link #source}, or a time-stretched WAV when {@link #rate} != 1 */
      final File file;
      final double rate;
      final MediaPlayer player;
      final Map<String, Object> info;
      final long durationMicros; // -1 if unknown
      volatile long currentMicros;

      Prepared(PlayableObject key, File source, boolean sourceTemporary, File file, double rate, MediaPlayer player,
            Map<String, Object> info, long durationMicros) {
         this.key = key;
         this.source = source;
         this.sourceTemporary = sourceTemporary;
         this.file = file;
         this.rate = rate;
         this.player = player;
         this.info = info;
         this.durationMicros = durationMicros;
      }

      void dispose() {
         try {
            fx(() -> {
               player.dispose();
               return null;
            });
         } catch (PlayerException e) {
            logger.warn("Could not dispose media player: " + e.getMessage());
         }
         if (!file.equals(source)) {
            file.delete(); // stretched copy
         }
         if (sourceTemporary && ownsSource) {
            source.delete();
         }
      }

      @Override
      public String toString() {
         return String.valueOf(key);
      }
   }

   private final Map<PlayableObject, Prepared> prefetchCache;
   private final ScheduledExecutorService eventThread;
   private final Path tempDir;

   private volatile Prepared current;
   private volatile int status = UNKNOWN;
   private volatile double rate;

   public JavaFxPlayerController(PropertiesConfiguration props) throws IOException {
      super(props);
      rate = clamp(props.getDouble("audio.rate", 1.0), MIN_RATE, MAX_RATE);
      final int prefetcher = Math.max(0, props.getInt("audio.cache.prefetcher", 1));
      prefetchCache = new LinkedHashMap<PlayableObject, Prepared>() {
         private static final long serialVersionUID = 1L;

         @Override
         protected boolean removeEldestEntry(Map.Entry<PlayableObject, Prepared> eldest) {
            if (size() > prefetcher) {
               if (eldest.getValue() != current) {
                  eldest.getValue().dispose();
               }
               return true;
            }
            return false;
         }
      };

      eventThread = Executors.newSingleThreadScheduledExecutor(r -> {
         Thread t = new Thread(r, "zekr-audio-events");
         t.setDaemon(true);
         return t;
      });
      eventThread.scheduleWithFixedDelay(this::reportProgress, PROGRESS_PERIOD_MS, PROGRESS_PERIOD_MS,
            TimeUnit.MILLISECONDS);

      tempDir = Files.createTempDirectory("zekr-audio-");
      Runtime.getRuntime().addShutdownHook(new Thread(this::deleteTempDir, "zekr-audio-cleanup"));
   }

   // ---------------------------------------------------------------------------------------------
   // Opening
   // ---------------------------------------------------------------------------------------------

   public void open(PlayableObject playableObject, boolean openForCaching) throws PlayerException {
      if (openForCaching) {
         synchronized (prefetchCache) {
            Prepared cached = prefetchCache.get(playableObject);
            if (cached != null && cached.rate == rate) {
               logger.debug("Already exists in cache: " + playableObject);
               closeUnusedStream(playableObject);
               return;
            }
            if (cached != null) { // built for another speed
               prefetchCache.remove(playableObject);
               if (cached != current) {
                  cached.dispose();
               }
            }
         }
         try {
            Prepared p = prepare(playableObject);
            synchronized (prefetchCache) {
               if (prefetchCache.containsKey(playableObject) || p.rate != rate) {
                  p.dispose(); // prepared concurrently by someone else, or speed changed meanwhile
               } else {
                  prefetchCache.put(playableObject, p);
               }
            }
         } catch (PlayerException e) {
            logger.error("Error occurred while opening playable object for cache.", e);
         }
         return;
      }

      fireEvent(BasicPlayerEvent.OPENING, -1, -1, playableObject);
      Prepared previous = current;
      if (previous != null) {
         stopQuietly(previous);
      }

      Prepared p;
      synchronized (prefetchCache) {
         p = prefetchCache.get(playableObject);
         if (p != null && p.rate != rate) { // built for another speed
            prefetchCache.remove(playableObject);
            if (p != previous) {
               p.dispose();
            }
            p = null;
         }
      }
      if (p != null) {
         closeUnusedStream(playableObject);
      } else {
         try {
            p = prepare(playableObject);
         } catch (PlayerException e) {
            status = STOPPED;
            throw new PlayerException("Error opening playable object: " + playableObject, e);
         }
      }

      current = p;
      currentPlayableObject = playableObject;
      currentAudioInfo = p.info;
      p.currentMicros = 0;
      status = OPENED;

      if (previous != null && previous != p && !isCached(previous)) {
         previous.dispose();
      }

      for (BasicPlayerListener l : playerListenerList) {
         try {
            l.opened(playableObject, p.info);
         } catch (RuntimeException e) {
            logger.error("Player listener failed on open.", e);
         }
      }
      fireEvent(BasicPlayerEvent.OPENED, -1, -1, playableObject);
   }

   private boolean isCached(Prepared p) {
      synchronized (prefetchCache) {
         return prefetchCache.get(p.key) == p;
      }
   }

   private Prepared prepare(PlayableObject po) throws PlayerException {
      File file;
      boolean temporary = false;
      try {
         if (po.getFile() != null) {
            file = po.getFile();
            if (!file.exists()) {
               throw new PlayerException("File not found: " + file);
            }
         } else if (po.getUrl() != null && "file".equalsIgnoreCase(po.getUrl().getProtocol())) {
            file = new File(po.getUrl().toURI());
         } else if (po.getUrl() != null) {
            String url = po.getUrl().toString();
            try (InputStream in = ApplicationConfig.getInstance().getNetworkController().openSteam(url, 5000)) {
               file = spool(in, url);
            }
            temporary = true;
         } else {
            try (InputStream in = po.getInputStream()) {
               String name = in instanceof NamedBufferedInputStream ? ((NamedBufferedInputStream) in).getName()
                     : null;
               file = spool(in, name);
            }
            temporary = true;
         }
      } catch (PlayerException e) {
         throw e;
      } catch (Exception e) {
         throw new PlayerException("Cannot read audio: " + po, e);
      }

      try {
         return build(po, file, temporary, rate);
      } catch (PlayerException e) {
         if (temporary) {
            file.delete();
         }
         throw e;
      }
   }

   /**
    * Builds a playable item from an already available source file. For a speed other than 1.0 the audio is
    * time-stretched (pitch preserved) into a WAV file which is then played at normal rate. Does not delete
    * <code>source</code> on failure.
    */
   private Prepared build(PlayableObject po, File source, boolean sourceTemporary, double r) throws PlayerException {
      File playback = source;
      if (Math.abs(r - 1.0) > 0.001) {
         try {
            long t = System.currentTimeMillis();
            playback = TimeStretcher.stretch(source, r, tempDir);
            logger.debug(String.format("Time-stretched %s to %.2fx in %d ms.", po, r, System.currentTimeMillis() - t));
         } catch (Exception e) {
            logger.warn(String.format("Cannot change speed of %s, playing at normal speed: %s", po, e));
         }
      }
      try {
         return createPlayer(po, source, sourceTemporary, playback, r);
      } catch (PlayerException e) {
         if (!playback.equals(source)) {
            playback.delete();
         }
         throw e;
      }
   }

   private File spool(InputStream in, String name) throws IOException {
      String ext = extensionOf(name);
      Path target = Files.createTempFile(tempDir, "aya-", "." + ext);
      Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
      if (Files.size(target) == 0) {
         Files.deleteIfExists(target);
         throw new IOException("Empty audio stream: " + name);
      }
      return target.toFile();
   }

   private static String extensionOf(String name) {
      if (name != null) {
         String path = name.replaceAll("[?#].*$", "");
         int dot = path.lastIndexOf('.');
         if (dot >= 0 && dot > path.lastIndexOf('/')) {
            String ext = path.substring(dot + 1).toLowerCase(Locale.ROOT);
            if (SUPPORTED_EXTENSIONS.contains(ext)) {
               return ext;
            }
         }
      }
      return "mp3";
   }

   private Prepared createPlayer(PlayableObject po, File source, boolean sourceTemporary, File file, double r)
         throws PlayerException {
      CountDownLatch ready = new CountDownLatch(1);
      MediaPlayer player = fx(() -> {
         MediaPlayer mp = new MediaPlayer(new Media(file.toURI().toString()));
         mp.setOnReady(ready::countDown);
         mp.setOnError(ready::countDown);
         if (mp.getStatus() == MediaPlayer.Status.READY) {
            ready.countDown();
         }
         return mp;
      });

      try {
         if (!ready.await(READY_TIMEOUT_SEC, TimeUnit.SECONDS)) {
            disposeQuietly(player);
            throw new PlayerException("Timed out opening audio: " + po);
         }
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
         disposeQuietly(player);
         throw new PlayerException("Interrupted while opening audio: " + po, e);
      }
      MediaException error = player.getError();
      if (error != null) {
         disposeQuietly(player);
         throw new PlayerException("Unsupported or corrupt audio (" + error.getType() + "): " + po, error);
      }

      Duration d = player.getMedia().getDuration();
      long durationMicros = d == null || d.isUnknown() || d.isIndefinite() ? -1 : Math.round(d.toMillis() * 1000);

      Map<String, Object> info = new HashMap<String, Object>();
      String ext = extensionOf(file.getName());
      info.put("audio.type", "wav".equals(ext) ? "wave" : ext); // same type names as Java Sound SPI
      info.put("audio.length.bytes", (int) Math.min(Integer.MAX_VALUE, file.length()));
      if (durationMicros > 0) {
         info.put("duration", Long.valueOf(durationMicros));
      }

      Prepared p = new Prepared(po, source, sourceTemporary, file, r, player, Collections.unmodifiableMap(info),
            durationMicros);
      fx(() -> {
         player.currentTimeProperty().addListener((obs, old, now) -> p.currentMicros = Math.round(now.toMillis() * 1000));
         player.setOnEndOfMedia(() -> onEndOfMedia(p));
         player.setOnError(() -> onPlaybackError(p));
         return null;
      });
      return p;
   }

   private void closeUnusedStream(PlayableObject po) {
      if (po.getInputStream() != null) {
         try {
            po.getInputStream().close();
         } catch (IOException e) {
            // ignore
         }
      }
   }

   // ---------------------------------------------------------------------------------------------
   // Playback control
   // ---------------------------------------------------------------------------------------------

   public void play() throws PlayerException {
      final Prepared p = requireCurrent();
      final double gain = clamp(volume / 100.0, 0, 1);
      fx(() -> {
         // start from the beginning: also needed when replaying an aya after end of media
         p.player.stop();
         p.player.setVolume(gain);
         p.player.play();
         return null;
      });
      p.currentMicros = 0;
      status = PLAYING;
      fireEvent(BasicPlayerEvent.PLAYING, 0, -1, null);
   }

   public void pause() throws PlayerException {
      final Prepared p = requireCurrent();
      fx(() -> {
         p.player.pause();
         return null;
      });
      status = PAUSED;
      fireEvent(BasicPlayerEvent.PAUSED, -1, -1, null);
   }

   public void resume() throws PlayerException {
      final Prepared p = requireCurrent();
      final double gain = clamp(volume / 100.0, 0, 1);
      fx(() -> {
         p.player.setVolume(gain);
         p.player.play();
         return null;
      });
      status = PLAYING;
      fireEvent(BasicPlayerEvent.RESUMED, -1, -1, null);
   }

   public void stop() throws PlayerException {
      Prepared p = current;
      if (p == null) {
         return;
      }
      fx(() -> {
         p.player.stop();
         return null;
      });
      p.currentMicros = 0;
      status = STOPPED;
      fireEvent(BasicPlayerEvent.STOPPED, -1, -1, null);
   }

   /**
    * Seeks to a byte offset. The offset is converted to a time position proportionally to the media length, since
    * the UI computes offsets from <code>audio.length.bytes</code> of {@link #getCurrentAudioInfo()}.
    */
   public long seek(long bytes) throws PlayerException {
      final Prepared p = requireCurrent();
      if (p.durationMicros <= 0) {
         throw new PlayerException("Seeking is not supported for " + p.key);
      }
      int length = (Integer) p.info.get("audio.length.bytes");
      final double fraction = length <= 0 ? 0 : clamp((double) bytes / length, 0, 1);
      fireEvent(BasicPlayerEvent.SEEKING, (int) bytes, fraction, null);
      fx(() -> {
         p.player.seek(Duration.millis(p.durationMicros / 1000.0 * fraction));
         return null;
      });
      p.currentMicros = Math.round(p.durationMicros * fraction);
      fireEvent(BasicPlayerEvent.SEEKED, (int) bytes, fraction, null);
      return bytes;
   }

   /** @param gain linear volume between 0.0 and 1.0 */
   public void setGain(double gain) throws PlayerException {
      final Prepared p = current;
      if (p == null) {
         return;
      }
      final double g = clamp(gain, 0, 1);
      fx(() -> {
         p.player.setVolume(g);
         return null;
      });
   }

   /** @param pan balance between -1.0 (left) and 1.0 (right) */
   public void setPan(double pan) throws PlayerException {
      final Prepared p = current;
      if (p == null) {
         return;
      }
      final double b = clamp(pan, -1, 1);
      fx(() -> {
         p.player.setBalance(b);
         return null;
      });
   }

   public int getStatus() {
      return status;
   }

   @Override
   public boolean isRateSupported() {
      return true;
   }

   @Override
   public double getRate() {
      return rate;
   }

   /**
    * Sets playback speed (between 0.5 and 2.0) without changing pitch. The current item is rebuilt at the new
    * speed and continues from the same relative position; pre-fetched items are dropped and fetched again.
    */
   @Override
   public void setRate(double rate) {
      final double r = clamp(rate, MIN_RATE, MAX_RATE);
      if (r == this.rate) {
         return;
      }
      this.rate = r;
      props.setProperty("audio.rate", r);

      synchronized (prefetchCache) {
         for (Prepared cached : prefetchCache.values()) {
            if (cached != current) {
               cached.dispose();
            }
         }
         prefetchCache.clear();
      }

      final Prepared old = current;
      if (old == null) {
         return;
      }
      final int st = status;
      final double fraction = old.durationMicros > 0 ? clamp((double) old.currentMicros / old.durationMicros, 0, 1)
            : 0;
      final Prepared p;
      try {
         p = build(old.key, old.source, old.sourceTemporary, r);
      } catch (PlayerException e) {
         logger.warn("Could not change playback speed: " + e.getMessage());
         return;
      }
      old.ownsSource = false; // the rebuilt item now owns the source file
      stopQuietly(old);
      current = p;
      currentAudioInfo = p.info;
      final double gain = clamp(volume / 100.0, 0, 1);
      final Duration at = Duration.millis(p.durationMicros > 0 ? p.durationMicros / 1000.0 * fraction : 0);
      p.currentMicros = Math.round(p.durationMicros * fraction);
      try {
         fx(() -> {
            p.player.setVolume(gain);
            if (st == PLAYING) {
               p.player.play();
               p.player.seek(at);
            } else if (st == PAUSED) {
               p.player.pause(); // seek has no effect on a stopped player
               p.player.seek(at);
            }
            return null;
         });
      } catch (PlayerException e) {
         logger.warn("Could not resume after speed change: " + e.getMessage());
      }
      old.dispose();
   }

   @Override
   public boolean isSeekSupported() {
      Prepared p = current;
      return p != null && p.durationMicros > 0;
   }

   private Prepared requireCurrent() throws PlayerException {
      Prepared p = current;
      if (p == null) {
         throw new PlayerException("No audio is opened.");
      }
      return p;
   }

   private void stopQuietly(Prepared p) {
      try {
         fx(() -> {
            p.player.stop();
            return null;
         });
      } catch (PlayerException e) {
         logger.warn("Could not stop player: " + e.getMessage());
      }
   }

   // ---------------------------------------------------------------------------------------------
   // JavaFX callbacks (JavaFX application thread)
   // ---------------------------------------------------------------------------------------------

   private void onEndOfMedia(Prepared p) {
      if (p != current || status != PLAYING) {
         return;
      }
      // same as BasicPlayer: status becomes STOPPED and only EOM is notified
      status = STOPPED;
      fireEvent(BasicPlayerEvent.EOM, -1, -1, null);
   }

   private void onPlaybackError(Prepared p) {
      logger.error("Playback error for " + p + ": " + p.player.getError());
      if (p == current && (status == PLAYING || status == PAUSED)) {
         status = STOPPED;
         fireEvent(BasicPlayerEvent.STOPPED, -1, -1, null);
      }
   }

   // ---------------------------------------------------------------------------------------------
   // Event delivery (event thread)
   // ---------------------------------------------------------------------------------------------

   private void fireEvent(final int code, final int position, final double value, final Object description) {
      eventThread.execute(() -> {
         BasicPlayerEvent event = new BasicPlayerEvent(this, code, position, value, description);
         for (BasicPlayerListener l : playerListenerList) {
            try {
               l.stateUpdated(event);
            } catch (Throwable t) {
               logger.error("Player listener failed on event " + event, t);
            }
         }
      });
   }

   private void reportProgress() {
      Prepared p = current;
      if (p == null || status != PLAYING || p.durationMicros <= 0) {
         return;
      }
      long micros = p.currentMicros;
      int length = (Integer) p.info.get("audio.length.bytes");
      int bytesRead = (int) Math.round(clamp((double) micros / p.durationMicros, 0, 1) * length);
      Map<String, Object> props = Collections.emptyMap();
      for (BasicPlayerListener l : playerListenerList) {
         try {
            l.progress(bytesRead, micros, null, props);
         } catch (Throwable t) {
            logger.error("Player listener failed on progress.", t);
         }
      }
   }

   // ---------------------------------------------------------------------------------------------
   // Helpers
   // ---------------------------------------------------------------------------------------------

   /**
    * Runs a task on the JavaFX application thread and waits for its result.
    */
   private static <T> T fx(Callable<T> task) throws PlayerException {
      if (Platform.isFxApplicationThread()) {
         try {
            return task.call();
         } catch (Exception e) {
            throw new PlayerException(e);
         }
      }
      FutureTask<T> future = new FutureTask<T>(task);
      Platform.runLater(future);
      try {
         return future.get(FX_CALL_TIMEOUT_SEC, TimeUnit.SECONDS);
      } catch (ExecutionException e) {
         throw new PlayerException(e.getCause());
      } catch (TimeoutException e) {
         throw new PlayerException("JavaFX media call timed out.", e);
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
         throw new PlayerException(e);
      }
   }

   private static void disposeQuietly(MediaPlayer player) {
      Platform.runLater(player::dispose);
   }

   private static double clamp(double v, double min, double max) {
      return Math.max(min, Math.min(max, v));
   }

   private void deleteTempDir() {
      File[] files = tempDir.toFile().listFiles();
      if (files != null) {
         for (File f : files) {
            f.delete();
         }
      }
      tempDir.toFile().delete();
   }

   /** Releases all players and temporary files. */
   public void dispose() {
      synchronized (prefetchCache) {
         for (Iterator<Prepared> it = prefetchCache.values().iterator(); it.hasNext();) {
            Prepared p = it.next();
            if (p != current) {
               p.dispose();
            }
            it.remove();
         }
      }
      Prepared p = current;
      current = null;
      if (p != null) {
         p.dispose();
      }
      eventThread.shutdownNow();
      deleteTempDir();
   }
}
