# Zekr

This project contains recovered source from the Zekr CVS repository.

## Maven build

Install Maven 3.8 or later and set `JAVA_HOME` to a JDK 21 installation. The Maven package build was verified on Windows with Maven 3.8.3 and JDK 21. From the repository root, build the JAR with:

```sh
mvn -f zekr-core/pom.xml clean package -DskipTests
```

The output is `zekr-core/target/zekr-core-1.1.0-SNAPSHOT.jar`. Use `mvn -f zekr-core/pom.xml clean verify` to run the full test suite. The Maven build uses SWT 3.136.0 for 64-bit Windows. The full test suite currently has eight errors in CustomPagingDataTest because the required custom paging data is missing.

The POM retains the original `src` and `test` directories and copies non-Java files from `src` into the JAR. JUnit 4 supplies compatibility for the original JUnit 3 tests. The `AllTests` suite is excluded from automatic discovery to avoid running its tests twice.

Tritonus JOrbis and JIntellitype remain in `zekr-core/vendor-repository` under `net.sf.zekr.legacy` coordinates. Other dependencies, including 64-bit Windows SWT, are resolved from Maven Central. The audio dependencies include a newer Maven-published Speex provider. MP3, Ogg Vorbis, and Speex decoding have been checked with sample files. The JAR is not a standalone distribution: running the application also requires its dependencies and the external `res` directory with the project directory as the working directory. Runtime compatibility has not yet been verified.

The old Ant release scripts are retained as historical references and contain machine-specific paths. They are not used by Maven. Import `zekr-core/pom.xml` as a Maven project in your IDE.
