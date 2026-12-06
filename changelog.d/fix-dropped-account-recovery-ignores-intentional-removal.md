### Bug Fixes

- **Removing a data source that a design still shows now survives a restart.** Such a removal looked, to the
  startup repair for an interrupted id migration, exactly like one lost by that interruption, so it restored the
  whole account list from a backup and undid the removal. The repair now skips ids the user removed on purpose.
