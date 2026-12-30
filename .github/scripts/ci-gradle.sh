#!/usr/bin/env bash
# Gradle's settings for GitHub's runners (4 cores, 16 GB), over the project's own, which are for a
# laptop. (9 GB with the parallel collector was tried in run 872: R8 took longer than with 4, as the
# machine had nothing left for the files; 6 with the usual collector leaves it room. Kotlin needs its
# 5: with 3 the largest screens ran it out of memory, run 876)
mkdir -p ~/.gradle
{
  echo "org.gradle.jvmargs=-Xmx6g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8"
  echo "kotlin.daemon.jvmargs=-Xmx5g"
  echo "org.gradle.parallel=true"
} >> ~/.gradle/gradle.properties
cat ~/.gradle/gradle.properties
