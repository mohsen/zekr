/*
 *               In the name of Allah
 * This file is part of The Zekr Project. Use is subject to
 * license terms.
 */
package net.sf.zekr.engine.audio;

import net.sf.zekr.common.config.GlobalConfig;
import net.sf.zekr.engine.log.Logger;

import org.apache.commons.configuration.PropertiesConfiguration;

/**
 * Creates the {@link PlayerController} selected by the <code>audio.engine</code> property:
 * <ul>
 * <li><code>javafx</code> (default): {@link JavaFxPlayerController}, on Windows only. Falls back to
 * <code>basic</code> if JavaFX is not available or cannot start, and on macOS and Linux, where a standalone JavaFX
 * toolkit conflicts with SWT.</li>
 * <li><code>basic</code>: {@link DefaultPlayerController} (JavaZoom BasicPlayer with Java Sound SPI decoders).</li>
 * </ul>
 */
public class PlayerControllerFactory {
   private static final Logger logger = Logger.getLogger(PlayerControllerFactory.class);

   public static final String ENGINE_JAVAFX = "javafx";
   public static final String ENGINE_BASIC = "basic";

   private static boolean javaFxFailed;

   public static PlayerController create(PropertiesConfiguration props) {
      String engine = props.getString("audio.engine", ENGINE_JAVAFX);
      if (ENGINE_JAVAFX.equalsIgnoreCase(engine) && !javaFxFailed) {
         if (GlobalConfig.isMac) {
            // SWT and JavaFX both need the main thread on macOS; a standalone JavaFX toolkit cannot start there.
            logger.info("JavaFX audio engine is not supported alongside SWT on macOS. Using basic engine.");
         } else if (GlobalConfig.isLinux) {
            // SWT and JavaFX would both run a GTK main loop (on different threads) in one process: not supported.
            logger.info("JavaFX audio engine is not supported alongside SWT/GTK on Linux. Using basic engine.");
         } else {
            try {
               JavaFxPlayerController.startFx();
               PlayerController pc = new JavaFxPlayerController(props);
               logger.info("Audio engine: JavaFX.");
               return pc;
            } catch (Throwable t) { // includes NoClassDefFoundError / UnsatisfiedLinkError if JavaFX is missing
               javaFxFailed = true;
               logger.warn("JavaFX audio engine is not available, falling back to basic engine: " + t);
            }
         }
      }
      logger.info("Audio engine: basic (JavaZoom BasicPlayer).");
      return new DefaultPlayerController(props);
   }
}
