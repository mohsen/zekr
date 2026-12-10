# Zekr

**Zekr** (ذکر) is an open-source desktop application for reading, listening to, searching, and studying the Quran. Created by Mohsen Saboorian and first released in 2005, it was designed to make the Quran and its translations accessible through a multilingual, extensible interface. [SourceForge](https://sourceforge.net/projects/zekr/) | [Persian Wikipedia](https://fa.wikipedia.org/wiki/%D8%B0%DA%A9%D8%B1_%28%D9%86%D8%B1%D9%85%E2%80%8C%D8%A7%D9%81%D8%B2%D8%A7%D8%B1%29) | [Indonesian Wikipedia](https://id.wikipedia.org/wiki/Zekr)

Zekr combines the Quran text with tools for navigation, research, and recitation:

- **Read and compare** the Quran and translations in several layouts, with multiple translations and configurable themes.
- **Search** Quran text and translations, including advanced queries, root search, and searches within selected passages.
- **Listen** to recitations from different reciters, using online or offline audio resources.
- **Navigate and bookmark** by verse, sura, juz, and hizb quarter, and organize bookmarks into groups.
- **Extend** the application with translations, recitations, and themes. Availability depends on the installed resources.

The original application was written in Java and JavaScript with the SWT desktop toolkit and distributed for Windows, Linux, and macOS. This repository revives the source recovered from Zekr's SourceForge CVS repository. The Maven build currently targets Java 21 and includes the Windows x86-64 SWT dependency; other platforms need their matching SWT dependency. Some historical resources and features still need verification during modernization.

Zekr is distributed under the **GNU General Public License version 2**. See the [license text](zekr-core/doc/license/gpl-2.0.txt) and the original [SourceForge project](https://sourceforge.net/projects/zekr/).

## Maven build

Install Maven 3.8 or later and set `JAVA_HOME` to a JDK 21 installation. The Maven package build was verified on Windows with Maven 3.8.3 and JDK 21. From the repository root, build the JAR with:

```sh
mvn -f zekr-core/pom.xml clean package -DskipTests
```

The output is `zekr-core/target/zekr-core-1.1.0-SNAPSHOT.jar`. Use `mvn -f zekr-core/pom.xml clean verify` to run the full test suite. The Maven build uses SWT 3.136.0 for 64-bit Windows. The full test suite currently has eight errors in CustomPagingDataTest because the required custom paging data is missing.

The POM retains the original `src` and `test` directories and copies non-Java files from `src` into the JAR. JUnit 4 supplies compatibility for the original JUnit 3 tests. The `AllTests` suite is excluded from automatic discovery to avoid running its tests twice.

Tritonus JOrbis and JIntellitype remain in `zekr-core/vendor-repository` under `net.sf.zekr.legacy` coordinates. Other dependencies, including 64-bit Windows SWT, are resolved from Maven Central. The audio dependencies include a newer Maven-published Speex provider. MP3, Ogg Vorbis, and Speex decoding have been checked with sample files. The JAR is not a standalone distribution: running the application also requires its dependencies and the external `res` directory with the project directory as the working directory. Runtime compatibility has not yet been verified.

The old Ant release scripts are retained as historical references and contain machine-specific paths. They are not used by Maven. Import `zekr-core/pom.xml` as a Maven project in your IDE.

Automatic update checks and the Help menu command are inactive while the original Zekr update service is unavailable. Existing update preferences do not turn checks back on.

Imported themes supply display preferences through `theme.properties`. The Maven build includes the templates and stylesheets used for rendering. An imported theme uses the Noor layout unless its name matches a bundled layout. Custom Velocity templates and stylesheets from older packs are no longer executed. Translation text is rendered as text, with Zekr line breaks and commentary formatting still supported.
