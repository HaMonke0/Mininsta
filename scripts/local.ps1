# Dot-source from the repository root to use the project-local SDK and JDK.
$env:JAVA_HOME = (Resolve-Path .tools/jdk-21.0.13.1+2).Path
$env:GRADLE_USER_HOME = "$PWD\.tools\cache"
$env:MININSTA_BT = "$PWD\.tools\android-15"
$env:MININSTA_PLATFORM = "$PWD\.tools\android-35\android.jar"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
