# Third-Party Notices

Typiq bundles or depends on the following third-party open-source libraries:

## JNativeHook (`com.github.kwhat:jnativehook:2.2.2`)
- **Project:** https://github.com/kwhat/jnativehook
- **License:** GNU Lesser General Public License v3.0 (LGPL-3.0) / GNU General Public License v3.0 (GPL-3.0) dual license.
- **Usage & Compliance:** Typiq links `jnativehook-2.2.2.jar` dynamically as an unmodified JAR dependency rather than shading or statically merging its classes. Recipients may replace or relink `jnativehook-2.2.2.jar` in the `app/` directory with a compatible LGPL-3.0 modified version under the terms of the LGPL v3.0.

## JUnit 5 (`org.junit.jupiter:junit-jupiter`) *(test scope only)*
- **Project:** https://junit.org/junit5/
- **License:** Eclipse Public License v2.0 (EPL-2.0)
- **Usage:** Used only during automated unit testing; not distributed in application runtime packages.
