bump: patch

### Changed
- When FPS is far below target, try a larger reversible quality reduction on one setting, falling back to the normal step if it fails.
- Log frame-time percentiles, sample counts and matched-control outcomes locally so rejected and accepted settings can be compared.
