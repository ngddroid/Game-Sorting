# Lumo Sort – QA report

Run: 2026-11-20 10:11

**23 / 24 checks passed**

## Levels (14/14)

| Result | Check | Detail |
|---|---|---|
| ✅ | goods L1 autoplay win | moves 1 / par 1 |
| ✅ | goods L2 autoplay win | moves 2 / par 3 |
| ✅ | goods L3 autoplay win | moves 2 / par 4 |
| ✅ | goods L4 autoplay win | moves 3 / par 5 |
| ✅ | goods L5 autoplay win | moves 4 / par 6 |
| ✅ | goods L6 autoplay win | moves 5 / par 7 |
| ✅ | goods L7 autoplay win | moves 4 / par 8 |
| ✅ | goods L8 autoplay win | moves 7 / par 9 |
| ✅ | goods L9 autoplay win | moves 6 / par 10 |
| ✅ | goods L10 autoplay win | moves 9 / par 11 |
| ✅ | goods L20 autoplay win | moves 5 / par 7 |
| ✅ | goods L500 autoplay win | moves 26 / par 40 |
| ✅ | goods L2000 autoplay win | moves 61 / par 96 |
| ✅ | goods L5000 autoplay win | moves 79 / par 159 |

## Stability (9/10)

| Result | Check | Detail |
|---|---|---|
| ✅ | water: smooth gameplay (janky < 5%) | frames 479, janky 1.04%, p90 32 ms |
| ✅ | bird: smooth gameplay (janky < 5%) | frames 483, janky 0.41%, p90 25 ms |
| ✅ | nut: smooth gameplay (janky < 5%) | frames 485, janky 0.41%, p90 26 ms |
| ❌ | rope: smooth gameplay (janky < 5%) | frames 450, janky 6.89%, p90 46 ms |
| ✅ | loop: smooth gameplay (janky < 5%) | frames 485, janky 0.41%, p90 27 ms |
| ✅ | goods: smooth gameplay (janky < 5%) | frames 485, janky 0.41%, p90 27 ms |
| ✅ | reef: smooth gameplay (janky < 5%) | frames 481, janky 0.83%, p90 27 ms |
| ✅ | release cold start < 2.5 s | [829, 364, 371] ms |
| ✅ | release: locked level says 'finish Level 1 first' (no ad button) | Level 2 is locked / Finish Level 1 first to unlock the next levels. / Play Level 1 / Cancel |
| ✅ | monkey stress (20000 events): no crash / ANR |  |

![sheet_levels](sheet_levels.png)
