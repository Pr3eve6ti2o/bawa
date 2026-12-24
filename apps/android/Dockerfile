# Reproducible debug build for the Bawa Android wallet.
# Supplied 2026-12-24 during the Bawa repo merge (F5 practice
# artefact). Builds the arm64 + universal debug APKs with the pinned
# debug identity; release signing stays owner-held and out of tree.
# Usage (from apps/android): docker build -t bawa-android .
FROM eclipse-temurin:17-jdk-jammy

ARG CMDTOOLS=https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
ENV ANDROID_HOME=/opt/android-sdk
ENV PATH=$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH

RUN apt-get update && apt-get install -y --no-install-recommends curl unzip \
    && rm -rf /var/lib/apt/lists/* \
    && mkdir -p $ANDROID_HOME/cmdline-tools \
    && curl -fsSL -o /tmp/cmdtools.zip $CMDTOOLS \
    && unzip -q /tmp/cmdtools.zip -d /tmp/cmdtools \
    && mv /tmp/cmdtools/cmdline-tools $ANDROID_HOME/cmdline-tools/latest \
    && yes | sdkmanager --licenses > /dev/null \
    && sdkmanager 'platform-tools' 'platforms;android-36' 'build-tools;36.0.0'

WORKDIR /src
COPY . .
RUN ./gradlew :app:assembleDebug --console=plain
