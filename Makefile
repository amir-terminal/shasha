# Make targets for CI and local use.

.PHONY: setup test lint build check install

setup:
	./gradlew --version

# Unit tests: core, the token generator (buildSrc) and the app (KeyRouter).
test:
	./gradlew :core:test :app:testGoogleDebugUnitTest :app:testAospDebugUnitTest
	./gradlew -p buildSrc test

# Kotlin compiles with warnings as errors in :core; Android lint aborts on errors in :app.
lint:
	./gradlew :core:compileKotlin :core:compileTestKotlin :app:lintGoogleDebug :app:lintAospDebug

# Android TV / Google TV and Fire TV / no-Play-Services debug builds.
build:
	./gradlew :app:assembleGoogleDebug :app:assembleAospDebug

check: test lint build

# Install the Google TV build on the connected emulator or device.
install:
	./gradlew :app:installGoogleDebug
