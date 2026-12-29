bump: patch

### Changed
- Prefer exact previously confirmed A/B/A knob transitions over unmeasured choices, and defer comparable previous no-gain transitions. Every trial still needs fresh confirmation; session-local hints are cleared on world, manual or optional-setting changes.
