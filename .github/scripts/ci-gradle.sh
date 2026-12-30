#!/usr/bin/env bash
# Gradle's settings for GitHub's runners (4 cores, 16 GB), over the project's own, which are for a
# laptop: R8 with 4 GB spent most of its five and a half minutes collecting garbage.
mkdir -p ~/.gradle
{
  echo "org.gradle.jvmargs=-Xmx9g -XX:MaxMetaspaceSize=1g -XX:+UseParallelGC -Dfile.encoding=UTF-8"
  echo "kotlin.daemon.jvmargs=-Xmx4g -XX:+UseParallelGC"
  echo "org.gradle.parallel=true"
} >> ~/.gradle/gradle.properties
cat ~/.gradle/gradle.properties
