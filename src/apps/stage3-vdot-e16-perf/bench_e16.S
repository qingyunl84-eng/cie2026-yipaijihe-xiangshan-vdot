# e16 (int16 x int16 -> int64) 256 轮天然 RAW 依赖链延迟测量汇编
# 与 stage3-vdot-perf-v2 保持完全一致的测量口径。

.equ LOOP_N, 256

.text
.option push
.option arch, +v

.macro PREAMBLE_E16
  li t0, 0x600
  csrs mstatus, t0
  csrw vstart, zero
  vsetivli zero, 8, e16, m1, tu, mu
  vle16.v v1, (a0)
  vle16.v v2, (a1)
  vmv.v.i v3, -1
.endm

.macro T_BEGIN
  rdcycle t2
.endm

.macro T_END
  rdcycle t3
  sub a0, t3, t2
.endm

# 1. 专用指令 e16 天然 RAW 依赖循环：vdot.vv v3, v3, v2
.balign 64
.globl bench_lat_vdot_e16
.type bench_lat_vdot_e16, @function
bench_lat_vdot_e16:
  PREAMBLE_E16
  vsetivli t0, 8, e16, m1, tu, mu
  li t5, LOOP_N
  T_BEGIN
1:
  .word 0x3a3121d7          # vdot.vv v3, v3, v2 (e16, m1, vl=8)
  addi t5, t5, -1
  bnez t5, 1b
  T_END
  ret
.size bench_lat_vdot_e16, .-bench_lat_vdot_e16

# 2. e16 标准 RVV 基线天然 RAW 依赖循环（vwmul e16->e32 + vwredsum e32->e64）
.balign 64
.globl bench_lat_baseline_e16
.type bench_lat_baseline_e16, @function
bench_lat_baseline_e16:
  PREAMBLE_E16
  li t5, LOOP_N
  T_BEGIN
1:
  vsetivli t0, 8, e16, m1, tu, mu
  vwmul.vv v4, v3, v2
  vsetivli zero, 8, e32, m2, tu, mu
  vwredsum.vs v3, v4, v3
  addi t5, t5, -1
  bnez t5, 1b
  T_END
  ret
.size bench_lat_baseline_e16, .-bench_lat_baseline_e16

# 3. 纯搬运依赖环（用于交叉验证）
.balign 64
.globl bench_lat_move_e16
.type bench_lat_move_e16, @function
bench_lat_move_e16:
  PREAMBLE_E16
  vsetivli zero, 8, e16, m1, tu, mu
  li t5, LOOP_N
  T_BEGIN
1:
  vmv.v.v v1, v3
  vmv.v.v v3, v1
  addi t5, t5, -1
  bnez t5, 1b
  T_END
  ret
.size bench_lat_move_e16, .-bench_lat_move_e16

# 4. 保留清零的 e16 基线搬运闭环（交叉验证）
.balign 64
.globl bench_lat_baseline_e16_mv
.type bench_lat_baseline_e16_mv, @function
bench_lat_baseline_e16_mv:
  PREAMBLE_E16
  li t5, LOOP_N
  T_BEGIN
1:
  vsetivli t0, 8, e16, m1, tu, mu
  vwmul.vv v4, v1, v2
  vsetivli zero, 4, e32, m1, tu, mu
  vmv.v.i v3, 0
  vsetivli zero, 8, e32, m2, tu, mu
  vwredsum.vs v3, v4, v3
  vsetivli zero, 8, e16, m1, tu, mu
  vmv.v.v v1, v3
  addi t5, t5, -1
  bnez t5, 1b
  T_END
  ret
.size bench_lat_baseline_e16_mv, .-bench_lat_baseline_e16_mv

# 5. 普通 vmul.vv (e16) 对照（验证 0 新增流水级）
.balign 64
.globl bench_lat_vmul_e16
.type bench_lat_vmul_e16, @function
bench_lat_vmul_e16:
  PREAMBLE_E16
  vsetivli t0, 8, e16, m1, tu, mu
  li t5, LOOP_N
  T_BEGIN
1:
  vmul.vv v3, v3, v2
  addi t5, t5, -1
  bnez t5, 1b
  T_END
  ret
.size bench_lat_vmul_e16, .-bench_lat_vmul_e16
.option pop
