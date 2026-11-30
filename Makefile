# Make targets used by CI (.github/workflows/ci.yml) and locally.
# Milestone 1: only :core exists. :app builds (google/aosp) and Android lint join in Milestone 2.

.PHONY: setup test lint check

setup:
	./gradlew --version

test:
	./gradlew :core:test

# Kotlin compiles with warnings as errors; Android lint arrives with :app.
lint:
	./gradlew :core:compileKotlin :core:compileTestKotlin

check:
	./gradlew :core:build
