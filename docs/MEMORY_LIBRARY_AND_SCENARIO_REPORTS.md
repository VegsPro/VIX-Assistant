# Markdown memory library and scenario reports

## Private Markdown library

VIX stores user knowledge in the app-private `files/vix-memory-library` directory. The library is separate from the optional user-selected workspace.

- Documents are Markdown `.md` files and may be organized in folders using relative paths, for example `Сортировка/Что-то.md`.
- The settings screen lists document path, short summary and size. Tapping a document opens an editor.
- Users can create, edit, rename, delete and import Markdown or plain-text files. Imported text is saved as Markdown.
- A generated `INDEX.md` lists every document and a short summary. `LIBRARY_CONTEXT.md` stores the user's editable context and ordering rules. Both are system-managed and not shown as ordinary documents.
- The user can set custom order by listing document paths in `LIBRARY_CONTEXT.md` as bullet lines, for example `- Сортировка/Что-то.md`. Other documents are sorted alphabetically.
- The planner receives the editable rules and generated index. It must read a source document through `memory.library` before using details not present in the index.
- The `memory.library` tool supports list, read, write, rename, delete, search, context_read and context_write. Writes are verified by reading the saved bytes back.
- Storage is local to the app and is not automatically uploaded to a cloud service. Each document is limited to 1 MiB; the generated context sent to the model is bounded.

## Scenario execution reports

The scenario store persists the latest run report locally, including each step's command, status and returned result. The settings screen shows the last report.

- Successful steps are marked `SUCCEEDED`.
- Permission pauses are marked `WAITING_FOR_PERMISSION` and keep the resume index.
- Failed steps stop the scenario and are marked `FAILED`.
- User cancellation is marked `CANCELLED`.
- Completion is announced explicitly as a count of successful steps, not just a generic "done".

The voice output uses the final truthful report. It does not claim that later steps ran after a failure or a permission pause.
