/*
 *               In the name of Allah
 * This file is part of The Zekr Project. Use is subject to
 * license terms.
 */
package net.sf.zekr.engine.audio;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;

import sonic.Sonic;

/**
 * Changes audio tempo while preserving pitch, using the Sonic library (pitch-synchronous overlap-add, tuned for
 * speech). Input is decoded with Java Sound SPIs (mp3spi for MP3) and the result is written as a 16-bit PCM WAV
 * file.
 */
public class TimeStretcher {
   private static final int BUFFER_BYTES = 16 * 1024;
   private static final int MAX_CONSECUTIVE_ZERO_READS = 1000;

   private TimeStretcher() {
   }

   /**
    * @param source audio file to stretch (any format readable by Java Sound SPIs available at runtime)
    * @param speed tempo factor: 0.75 means slower, 1.25 means faster; pitch is preserved
    * @param dir directory to write the result into
    * @return a new WAV file; caller owns (and should delete) it
    */
   public static File stretch(File source, double speed, Path dir) throws IOException, UnsupportedAudioFileException {
      Path raw = Files.createTempFile(dir, "stretch-", ".pcm");
      Path wav = Files.createTempFile(dir, "aya-", ".wav");
      try {
         AudioFormat pcmFormat;
         long frames = 0;
         try (AudioInputStream encoded = openEncoded(source);
               AudioInputStream pcm = toPcm16le(encoded);
               OutputStream out = new BufferedOutputStream(new FileOutputStream(raw.toFile()), BUFFER_BYTES)) {
            pcmFormat = pcm.getFormat();
            int channels = pcmFormat.getChannels();
            int frameBytes = 2 * channels;

            Sonic sonic = new Sonic(Math.round(pcmFormat.getSampleRate()), channels);
            sonic.setSpeed((float) speed);
            sonic.setPitch(1.0f);
            sonic.setRate(1.0f);
            sonic.setQuality(0); // "virtually as good as 1, but very much faster"

            byte[] in = new byte[BUFFER_BYTES];
            byte[] outBuf = new byte[BUFFER_BYTES * 4];
            int pending = 0; // bytes of an incomplete frame kept for the next read
            int n;
            int zeroReads = 0;
            // Only -1 means end of stream: the MP3 decoder sometimes returns 0 bytes in the middle of a file
            // (e.g. while it skips a non-audio frame).
            while ((n = pcm.read(in, pending, in.length - pending)) != -1) {
               if (n == 0) {
                  if (++zeroReads > MAX_CONSECUTIVE_ZERO_READS) {
                     throw new IOException("Audio decoder makes no progress: " + source);
                  }
                  continue;
               }
               zeroReads = 0;
               int total = pending + n;
               int usable = total - total % frameBytes;
               sonic.writeBytesToStream(in, usable);
               pending = total - usable;
               System.arraycopy(in, usable, in, 0, pending);
               frames += drain(sonic, outBuf, out, frameBytes);
            }
            sonic.flushStream();
            frames += drain(sonic, outBuf, out, frameBytes);
         }
         if (frames == 0) {
            throw new IOException("No audio decoded from " + source);
         }

         try (InputStream rawIn = new BufferedInputStream(new FileInputStream(raw.toFile()), BUFFER_BYTES);
               AudioInputStream result = new AudioInputStream(rawIn, pcmFormat, frames)) {
            AudioSystem.write(result, AudioFileFormat.Type.WAVE, wav.toFile());
         }
         return wav.toFile();
      } catch (IOException | UnsupportedAudioFileException | RuntimeException e) {
         Files.deleteIfExists(wav);
         throw e;
      } finally {
         Files.deleteIfExists(raw);
      }
   }

   /**
    * Opens MP3 with mp3spi's reader directly: generic {@link AudioSystem} lookup tries every installed reader in an
    * unspecified order, and some of them (e.g. the Speex reader) fail with an {@link IOException} on files they do
    * not understand instead of declining them.
    */
   private static AudioInputStream openEncoded(File source) throws IOException, UnsupportedAudioFileException {
      if (source.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".mp3")) {
         return new javazoom.spi.mpeg.sampled.file.MpegAudioFileReader().getAudioInputStream(source);
      }
      return AudioSystem.getAudioInputStream(source);
   }

   private static long drain(Sonic sonic, byte[] buf, OutputStream out, int frameBytes) throws IOException {
      long frames = 0;
      int n;
      while ((n = sonic.readBytesFromStream(buf, buf.length)) > 0) {
         out.write(buf, 0, n);
         frames += n / frameBytes;
      }
      return frames;
   }

   /** Decodes to signed 16-bit little-endian PCM, as Sonic's byte interface expects. */
   private static AudioInputStream toPcm16le(AudioInputStream encoded) {
      AudioFormat base = encoded.getFormat();
      int channels = base.getChannels();
      float sampleRate = base.getSampleRate();
      AudioFormat target = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, sampleRate, 16, channels, 2 * channels,
            sampleRate, false);
      if (base.matches(target)) {
         return encoded;
      }
      if (AudioSystem.isConversionSupported(target, base)) {
         return AudioSystem.getAudioInputStream(target, encoded);
      }
      // two steps: decode (e.g. MP3 -> big-endian PCM), then fix sample size/endianness
      AudioInputStream decoded = AudioSystem.getAudioInputStream(AudioFormat.Encoding.PCM_SIGNED, encoded);
      return AudioSystem.getAudioInputStream(target, decoded);
   }
}
