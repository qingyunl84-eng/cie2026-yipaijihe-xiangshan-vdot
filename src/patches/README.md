# 补丁说明

本目录的**三份补丁是一次性累积补丁**：直接作用于 README 第四节记录的基线提交，
打完之后得到的就是选拔赛最终代码，不需要再叠加任何增量补丁。

| 补丁 | 作用仓库 | 目标目录 | 改动文件 |
|---|---|---|---|
| `xiangshan-vdot.patch` | [OpenXiangShan/XiangShan](https://github.com/OpenXiangShan/XiangShan) | `$NOOP_HOME` | `decode/Instructions.scala`、`decode/VecDecoder.scala`、`fu/wrapper/VIMacU.scala`、`fu/wrapper/VdotReduction.scala`（新建） |
| `yunsuan-vdot.patch` | [OpenXiangShan/yunsuan](https://github.com/OpenXiangShan/yunsuan) | `$NOOP_HOME/yunsuan` | `encoding/Opcode/VimacOpcode.scala`、`package.scala`、`vector/vectorIMAC/VIMac64b.scala` |
| `nemu-vdot.patch` | [OpenXiangShan/NEMU](https://github.com/OpenXiangShan/NEMU) | `$NEMU_HOME` | `include/isa-all-instr.h`、`instr/rvv/decode.h`、`instr/rvv/vcompute.h` |

## 用法

```bash
export NOOP_HOME=~/xs-env/XiangShan
export NEMU_HOME=~/xs-env/NEMU

git -C "$NOOP_HOME"         apply src/patches/xiangshan-vdot.patch
git -C "$NOOP_HOME/yunsuan" apply src/patches/yunsuan-vdot.patch
git -C "$NEMU_HOME"         apply src/patches/nemu-vdot.patch
```

或直接执行 `bash scripts/01-apply-patches.sh`，脚本会先 `--check` 再应用，任一失败即中止。

## 基线

补丁的上下文行与下列提交严格对应，换提交会打不上，这不是补丁的问题：

| 工程 | 基线提交 |
|---|---|
| XiangShan | `16ae9ddcda54fc9a2fddffad73174cf793ac7814` |
| yunsuan | `cadd3c2f43096e253d61296b33ac697be8354e29` |
| NEMU | `53bcb5686f8fd05248ae98546b7dc04bdca1bbb0` |

## 验证记录

三份补丁均在**全新基线树**上实测过（2026-12-08）：

- `git apply` 全部报 `Applied ... cleanly`，无 fuzz、无 reject
- 香山产物 `VIMacU.scala`、`VdotReduction.scala` 与 `src/rtl/` 下最终文件**逐字节一致**
- NEMU 产物 `vcompute.h` 与最终参考模型**逐字节一致**

`src/rtl/` 与 `src/ppa/` 里的文件是最终状态的快照，便于直接阅读和比对；
**复现请以补丁为准**。

## 关于 `初赛/`

`初赛/` 存放初赛版本的香山与 NEMU 补丁，仅供追溯，不要与上层补丁同时使用——
两者都作用于同一基线，同时打会冲突。

初赛的 yunsuan 补丁与选拔赛完全相同（选拔赛未改动 yunsuan），故未在 `初赛/` 中重复存放。

> 历史提示：选拔赛交付时曾附带名为 `*-e16.patch` 的增量补丁，那是相对"初赛已合入
> **且** `VdotReduction.scala` 已抽离"状态的 diff，其中 VIMacU 的上下文与初赛补丁的
> 结果不匹配、`VdotReduction.scala` 在初赛状态并不存在，按顺序叠加必然失败。
> 该增量已被本目录的累积补丁取代并删除。
