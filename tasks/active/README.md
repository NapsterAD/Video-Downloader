# Active Task Contracts

One JSON file per approved unit of work. The filename matches the task id
(`NOVA-100.json`). `_template.json` is a starting point and is skipped by the
validator.

Rules:

1. A contract must validate against `harness/task-schema.json`.
2. `status` moves through the lifecycle in `harness/policies/agent-policy.md`;
   `done` requires evidence tied to the verified revision and owner approval.
3. `allowed_paths` is a hard scope boundary. Editing outside it needs an amended
   contract, not a verbal exception.
4. `base_commit` is the revision the work started from. It is `null` only for a
   `proposed` task.
5. `required_checks` must name gates from `harness/quality-gates.yaml`.
6. A blocked task records the blocker and the next safe action in `PROGRESS.md`.

Validate all active contracts:

```powershell
powershell -NoProfile -File .\harness\validators\validate-task.ps1
```

There is currently one active contract: `NOVA-100.json` (framework adoption).
