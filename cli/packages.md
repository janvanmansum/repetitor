# Module cli

The program `repetitor` for the command line. It only reads the options and shows the results; the work is done by `core`.

# Package repetitor.cli

## Command-line interface

The commands, each in a class of its own: [InfoCommand][repetitor.cli.InfoCommand] shows how a score is understood,
[RenderCommand][repetitor.cli.RenderCommand] makes the practice files, [InitCommand][repetitor.cli.InitCommand] writes a settings
file for a score, and [ConfigCommand][repetitor.cli.ConfigCommand] shows where the settings of the program are.

The options of `render` that are settings are in [SettingOptions][repetitor.cli.SettingOptions], which turns them into the last
layer of the settings.
