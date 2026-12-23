# Android Game AI Agent

[한국어](README.md) | [English](README.en.md)

An offline reinforcement learning experiment that observes the screen and learns controls entirely on an Android device.

## Purpose

This research project explores how far screen recognition, reward calculation, learning and control can go on a phone alone, without root access or a server. The app has no internet permission, and collected experience and trained models stay on the device.

## Features

- Observes games through screen sharing and an accessibility service
- Reads scores and end states with on-device OCR
- Convolutional DQN with 64×64 screen input and a saved model for each game
- Tap, swipe and joystick control, with a pause when human input is detected
- Evaluation mode that compares the agent with random actions
- Checks intended to avoid payment and advertising screens

## Architecture

```text
Screen capture ─▶ OCR / visual features ─▶ Reward ─▶ DQN policy ─▶ Safety checks ─▶ Gesture
                                             ▲            │
                                             └─ Experience storage and learning ◀┘
```

## Technical challenges

- **Cost of learning on a phone:** A small convolutional network of about 70,000 parameters is implemented directly, and training slows down as the device heats up.
- **False rewards:** A sudden jump in score is confirmed on the next observation before it counts.
- **User first:** Automatic control stops when human input is detected.

## Tech stack

Java, Android SDK, MediaProjection, Accessibility Service, ML Kit, LiteRT-LM, Gradle

## Build

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

[Architecture](docs/ARCHITECTURE.md) · [Roadmap](docs/ROADMAP.md) · [Changelog](docs/CHANGELOG.md)

## Status

- [x] Full loop of observation, reward, learning and control
- [x] Learning history per game and an evaluation mode
- [x] Unit tests for learning, rewards and gestures

## TODO

- [ ] Measure performance against random actions in real games
- [ ] Measure heat and battery use over long runs
- [ ] Improve target recognition on screens without labels

This is an experiment and does not work with every game. Use it only with games that allow automated control. AI coding tools were used during development.
