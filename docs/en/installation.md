# Installation

You need [MuseScore Studio 4](https://musescore.org/en/download). For repetitor itself there are two kinds of files on
the [releases page](https://github.com/janvanmansum/repetitor/releases):

| File | For |
|---|---|
| `repetitor-<version>-linux-x64.tar.gz` | Linux |
| `repetitor-<version>-windows-x64.zip` | Windows |
| `repetitor-<version>-macos-arm64.tar.gz` | Mac with an Apple processor (M1 or newer) |
| `repetitor-<version>-macos-x64.tar.gz` | Mac with an Intel processor |
| `repetitor-<version>-java21.zip` | any system that already has Java 21 or newer |

The first four are bundles with their own Java: you do not have to install anything else.

## Unpacking and starting

repetitor is a command-line program. Unpack the file in a permanent place. The program is then:

| File | Program |
|---|---|
| Linux | `repetitor/bin/repetitor` |
| Windows | `repetitor\repetitor.exe` |
| macOS | `repetitor.app/Contents/MacOS/repetitor` |
| `java21` | `bin/repetitor`, on Windows `bin\repetitor.bat` |

Add the directory of the program to your `PATH` to be able to start it as `repetitor` from anywhere.

The bundles are not signed, so Windows and macOS may warn about them:

- Windows: in the SmartScreen window, choose "More info" and then "Run anyway".
- macOS: after unpacking, remove the block with `xattr -dr com.apple.quarantine repetitor.app`.

## First time

```shell
repetitor config --init
```

This writes the files with the [settings](settings.md), and shows where they are and which MuseScore was found.
The directory depends on the system:

| System | Directory |
|---|---|
| Linux | `~/.config/repetitor` |
| Windows | `%APPDATA%\repetitor` |
| macOS | `~/Library/Application Support/repetitor` |
