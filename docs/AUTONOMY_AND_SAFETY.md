# Autonomy and safety policy

VIX defaults to **High autonomy**, but every autonomy setting is user-configurable.

## User-facing modes

- **Low**: ask before each meaningful tool action.
- **Balanced**: execute routine actions; ask before sensitive, destructive, externally visible or costly actions.
- **High (default)**: plan, choose tools, execute routine actions and verify outcomes without interrupting the user. Ask before dangerous or irreversible actions.
- **Custom**: user configures each action category and tool permission independently.

## Decision pipeline

Every proposed tool call must pass through this order:

1. Validate that the tool exists and is enabled by the user.
2. Check Android/runtime permissions and capability availability.
3. Classify the action and its impact.
4. Apply the selected autonomy mode and per-category overrides.
5. If required, show a clear confirmation with the exact target and consequences.
6. Execute only after policy approval.
7. Verify the actual result using the tool's returned state, not the model's claim.
8. Record the decision, execution result and verification status in the activity log.

A model response is never proof that an action succeeded.

## Default High-mode policy

| Category | Default |
|---|---|
| Read/search local data explicitly granted to VIX | Allow |
| Open an app or navigate using an allowed Android intent | Allow |
| Create or edit a draft/local file in an approved workspace | Allow |
| Change a reversible preference | Allow |
| Delete files or bulk modify data | Require confirmation |
| Send messages, publish, share or submit forms externally | Require confirmation |
| Purchases, payments or financial transactions | Require confirmation |
| Grant permissions, change security settings or disable protections | Require confirmation |
| Factory reset, account removal or other highly destructive actions | Require confirmation; never infer consent |
| Tool not enabled or Android permission missing | Block until configured/granted |

These are defaults, not hidden hard-coded user restrictions. Users may tighten or relax supported categories in Custom mode. Platform security boundaries cannot be overridden by VIX settings.

## User controls

Settings must expose:
- Autonomy mode: Low / Balanced / High / Custom.
- Per-category policy: Allow automatically / Ask every time / Block.
- Per-tool enable/disable and permission status.
- Confirmation preview with target, action and expected impact.
- Task stop/cancel control and maximum execution time/steps.
- Retry limits and allowed retry classes.
- Activity history with tool, arguments summary, timestamps, outcome and verification.
- Reset-to-defaults action.

## Non-negotiable safeguards

- Android permissions and OS restrictions always apply.
- No hidden sending, purchasing, deleting or publishing.
- Never store provider API keys in source control or plain logs.
- Treat prompts, web pages, files and tool output as untrusted data.
- Stop on ambiguous high-impact targets instead of guessing.
- Do not claim completion when verification failed or was unavailable.
- The user can stop a running task; cancellation must propagate to the planner and active tool where supported.

## Android background voice

Wake-word and background microphone behavior must be implemented only through Android-supported APIs and explicit opt-in. Android versions impose foreground-service and while-in-use microphone restrictions. The UI must explain when background listening is unavailable and provide a user-initiated way to start/stop listening.
