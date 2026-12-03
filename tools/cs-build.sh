#!/bin/bash
cd /tmp
curl -sL https://api.adoptium.net/v3/binary/latest/17/ga/linux/x64/jdk/hotspot/normal/eclipse -o j.tgz
tar xzf j.tgz
export JAVA_HOME=$(echo /tmp/jdk-17*)
export PATH=$JAVA_HOME/bin:$PATH
curl -sL https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip -o c.zip
unzip -qo c.zip
mkdir -p sdk/cmdline-tools
rm -rf sdk/cmdline-tools/latest
mv cmdline-tools sdk/cmdline-tools/latest
export ANDROID_HOME=/tmp/sdk
yes | sdk/cmdline-tools/latest/bin/sdkmanager --licenses > /dev/null
cd /workspaces/Beatify
git pull -q
echo sdk.dir=/tmp/sdk > local.properties
keytool -genkeypair -keystore /tmp/t.jks -alias t -keyalg RSA -keysize 2048 -validity 9999 -storepass testpass1 -keypass testpass1 -dname CN=T
printf 'storeFile=/tmp/t.jks\nstorePassword=testpass1\nkeyAlias=t\nkeyPassword=testpass1\n' > keystore.properties
chmod +x gradlew
./gradlew :app:assembleProdRelease --no-daemon -Dorg.gradle.jvmargs=-Xmx4g
echo BUILD_EXIT=$?
