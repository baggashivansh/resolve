# Resolve third-party notices — source release candidate

Scope: the source-only Resolve competition archive. It includes Resolve, build manifests and Maven Wrapper scripts. It does not include installed npm or Maven dependencies, generated browser JavaScript, a prebuilt JAR, the test browser, or a container. The README fetches dependencies from their artifact repositories during a local build.

## Apache Maven Wrapper 3.3.4

Resolve carries the upstream script headers. The original ASF notice follows verbatim.
Apache Maven Wrapper
Copyright 2013-2022 The Apache Software Foundation

This product includes software developed at
The Apache Software Foundation (http://www.apache.org/).

The original idea and initial implementation of the maven-wrapper module is derived 
from the Gradle Wrapper which was written originally by Hans Dockter and Adam Murdoch.
Copyright 2007 the original author or authors.

The scripts, wrapper properties and notice use the Apache License, Version 2.0. Include the full license text with redistribution. Maven 3.10.0 itself is fetched and checksum-verified, and is absent from this source archive.

## Build inputs

The release locks Next.js, React and React DOM via the npm lockfile and resolves Java dependencies through the Maven manifests. This archive distributes their declarations, not their code. Keep the upstream terms where distributing a separately generated browser bundle or JAR. Earlier inventories identified Next and vendored browser modules, the MIT Turbopack runtime, 68 Java libraries, and missing embedded notices in 16 JARs. Sharp/libvips are optional build inputs and were absent from the inspected production application artifacts. Any future prebuilt binary or image requires its own notice inventory, source-obligation review and Logback option decision.

The project LICENSE candidate is the verbatim Apache License 2.0 text. The owner must confirm project rights, license choice and attribution before public distribution. This draft does not certify a future binary distribution.
