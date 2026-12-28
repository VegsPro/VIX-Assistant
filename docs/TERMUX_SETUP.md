# Termux integration setup

VIX Assistant uses Termux's official RUN_COMMAND intent. It does not install packages or change Termux settings automatically.

## Requirements

1. Install the main Termux app from a supported distribution source.
2. Use Termux version 0.109 or newer for command-result callbacks.
3. In Android Settings, open Apps -> VIX Assistant -> Permissions -> Additional permissions and grant **Run commands in Termux environment**.
4. Open Termux and edit `~/.termux/termux.properties`.
5. Add or set:
   ```properties
   allow-external-apps=true
   ```
6. Run `termux-reload-settings` or restart Termux.

Both the Android permission and the Termux `allow-external-apps` property are mandatory security gates. VIX never changes the Termux property for you.

## Running commands

Use a direct request such as:

```text
Векс, выполни в Termux uname -a
```

VIX displays the exact command in an approval dialog before sending it. The command runs as the Termux app user, not as the VIX app user. Output, errors and exit status are returned through a PendingIntent when supported.

Do not approve commands you do not understand. A shell command can read, modify or delete data in your Termux environment. If Termux has been granted access to shared storage or root, commands may affect those resources too.

## Limits

- VIX does not grant Android permissions or enable `allow-external-apps`.
- A command that runs for a long time may outlive VIX's wait window.
- Cancelling a task in VIX does not guarantee that an already-started Termux process is terminated.
- Background execution and command result delivery depend on Termux version and Android background restrictions.

See the [official RUN_COMMAND documentation](https://github.com/termux/termux-app/wiki/RUN_COMMAND-Intent) for current Termux-specific behavior.
