# lib/ (not included in the submission)

The scripts expect these third-party files here, at exactly these versions. They are public and redistributed under their own licenses, so they are not committed. Together they take about 294 MB.

| Path | Version | Source |
| :--- | :--- | :--- |
| `daikon-5.9.0/` (must contain `daikon.jar`) | Daikon 5.9.0 | Daikon distribution (University of Washington PLSE) |
| `evosuite-1.2.0.jar` | 1.2.0 | EvoSuite GitHub releases |
| `evosuite-standalone-runtime-1.2.0.jar` | 1.2.0 | EvoSuite GitHub releases / Maven Central |
| `junit-4.13.2.jar` | 4.13.2 | Maven Central |
| `hamcrest-core-1.3.jar` | 1.3 | Maven Central |
| `commons-io-2.23.0-20261206.140940-238.jar` | 2.23.0-SNAPSHOT (build 20261206.140940-238) | Apache snapshots repository |
| `commons-lang3-3.22.0.jar` | 3.22.0 | Maven Central |
| `oracle/junit-platform-console-standalone-1.11.4.jar` | 1.11.4 | Maven Central |
| `oracle/junit-pioneer-2.3.0.jar` | 2.3.0 | Maven Central |
| `oracle/mockito-core-5.14.2.jar` | 5.14.2 | Maven Central |
| `oracle/byte-buddy-1.15.11.jar`, `oracle/byte-buddy-agent-1.15.11.jar` | 1.15.11 | Maven Central |
| `oracle/objenesis-3.3.jar` | 3.3 | Maven Central |

Notes:
* Keep exactly one `commons-io-*.jar` and one `commons-lang3-*.jar` here. Every `lib/commons-*.jar` goes on the classpath, and older releases do not compile the V1 sources (README, section 2).
* Apache snapshot builds are deleted after a while. If the exact commons-io snapshot is no longer available, build commons-io at the pinned commit `2692e2477a` (`oracle_private/PROVENANCE.md`) and put that jar here.
