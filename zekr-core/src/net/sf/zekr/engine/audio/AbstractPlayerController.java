/*
 *               In the name of Allah
 * This file is part of The Zekr Project. Use is subject to
 * license terms.
 */
package net.sf.zekr.engine.audio;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import javazoom.jlgui.basicplayer.BasicPlayerListener;
import net.sf.zekr.common.config.ApplicationConfig;

import org.apache.commons.configuration.PropertiesConfiguration;

/**
 * Engine-independent part of a {@link PlayerController}: user settings (volume, repeat, interval, play scope),
 * listener registration and recitation index bookkeeping. Subclasses implement the actual audio engine.
 */
public abstract class AbstractPlayerController implements PlayerController {
   protected final PropertiesConfiguration props;
   protected int volume;
   protected int interval; // wait between two ayas (in milliseconds)
   protected int repeatTime;
   protected PlayingItem playingItem;
   protected String playScope;
   protected int currentAudioIndex;

   protected volatile PlayableObject currentPlayableObject;
   @SuppressWarnings("rawtypes")
   protected volatile Map currentAudioInfo;
   protected final List<BasicPlayerListener> playerListenerList = new CopyOnWriteArrayList<BasicPlayerListener>();

   protected AbstractPlayerController(PropertiesConfiguration props) {
      this.props = props;
      volume = props.getInt("audio.volume", 50);
      repeatTime = props.getInt("audio.repeatTime", 1);
      interval = props.getInt("audio.interval", 0);
      playScope = props.getString("audio.playScope", "continuous");
   }

   public void open(PlayableObject playableObject) throws PlayerException {
      open(playableObject, false);
   }

   protected void updateVolumeSilently() {
      try {
         setGain(volume / 100.0);
      } catch (PlayerException e) {
         // ignore
      }
   }

   public void addBasicPlayerListener(BasicPlayerListener bpl) {
      playerListenerList.add(bpl);
   }

   public Collection<BasicPlayerListener> getListeners() {
      return playerListenerList;
   }

   public void removeBasicPlayerListener(BasicPlayerListener bpl) {
      playerListenerList.remove(bpl);
   }

   /**
    * Sets volume. It is applied to the player only if player status is {@link PlayerController#PLAYING} or
    * {@link PlayerController#PAUSED}
    *
    * @param volume a number between 0 to 100
    */
   public void setVolume(int volume) {
      this.volume = volume;
      props.setProperty("audio.volume", volume);

      int stat = getStatus();
      if (stat == PLAYING || stat == PAUSED) {
         setGain(volume / 100.0);
      }
   }

   public int getVolume() {
      return volume;
   }

   public boolean isMultiAya() {
      return !PS_AYA.equals(playScope);
   }

   public int getInterval() {
      return interval;
   }

   public void setInterval(int interval) {
      this.interval = interval;
      props.setProperty("audio.interval", interval);
   }

   public int getRepeatTime() {
      return repeatTime;
   }

   public void setRepeatTime(int repeatTime) {
      this.repeatTime = repeatTime;
      props.setProperty("audio.repeatTime", repeatTime);
   }

   public PlayingItem getPlayingItem() {
      return playingItem;
   }

   public void setPlayingItem(PlayingItem playingItem) {
      this.playingItem = playingItem;
   }

   public PlayableObject getCurrentPlayableObject() {
      return currentPlayableObject;
   }

   public String getPlayScope() {
      return playScope;
   }

   public void setPlayScope(String playScope) {
      this.playScope = playScope;
      props.setProperty("audio.playScope", playScope);
   }

   @SuppressWarnings("rawtypes")
   public Map getCurrentAudioInfo() {
      return currentAudioInfo;
   }

   public int getCurrentAudioIndex() {
      return currentAudioIndex;
   }

   public void setCurrentAudioIndex(int currentAudioIndex) {
      this.currentAudioIndex = currentAudioIndex;
   }

   public int getRecitationCount() {
      return ApplicationConfig.getInstance().getAudio().getCurrentList().size();
   }

   public boolean isLastRecitation() {
      return getCurrentAudioIndex() + 1 >= getRecitationCount();
   }

   public boolean gotoNextAudio() {
      if (getCurrentAudioIndex() + 1 >= getRecitationCount()) {
         currentAudioIndex = 0; // reset
         return true;
      } else {
         currentAudioIndex++;
         return false;
      }
   }

}
