# Requires running from the project root. Uses JDK 21 for Gradle.
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.11.10-hotspot"
& "$PSScriptRoot\..\gradlew.bat" :app:testDebugUnitTest
