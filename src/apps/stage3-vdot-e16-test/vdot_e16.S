# e16 (int16 x int16 -> int64) vdot.vv 与标准 RVV 基线汇编接口
# unsigned long run_vdot_e16(const int16_t *a, const int16_t *b, uint8_t *out)
# unsigned long run_baseline_e16(const int16_t *a, const int16_t *b, uint8_t *out)

.text
.option push
.option arch, +v

.balign 64
.globl run_vdot_e16
.type run_vdot_e16, @function
run_vdot_e16:
  li t0, 0x600
  csrs mstatus, t0
  csrw vstart, zero

  # 加载全部 8 个 int16 元素（128 位），并把 v3 预填全 1 检查高 64 位清零。
  vsetivli t0, 8, e16, m1, tu, mu
  vle16.v v1, (a0)
  vle16.v v2, (a1)
  vmv.v.i v3, -1

  # 执行 vdot.vv v3, v1, v2（OPMVV 编码 0x3a1121d7，当前 vtype 为 e16, m1, vl=8）
  .word 0x3a1121d7

  # 按字节存回整个 16 字节 v3
  vsetivli zero, 16, e8, m1, tu, mu
  vse8.v v3, (a2)
  mv a0, t0
  ret
.size run_vdot_e16, .-run_vdot_e16

.balign 64
.globl run_baseline_e16
.type run_baseline_e16, @function
run_baseline_e16:
  li t0, 0x600
  csrs mstatus, t0
  csrw vstart, zero

  # e16, m1, vl=8 加载 8 个 int16 元素
  vsetivli t0, 8, e16, m1, tu, mu
  vle16.v v1, (a0)
  vle16.v v2, (a1)

  # 有符号 16x16 -> 32 位加宽乘法，8 个 32 位乘积占 256 位，落在 (v4, v5) 即 m2
  vwmul.vv v4, v1, v2

  # 切到 e32, m2, vl=8；用 vmv.v.i 清零 v3（低 64 位累加初值 + 高 64 位清零）
  vsetivli zero, 4, e32, m1, tu, mu
  vmv.v.i v3, 0

  # 切到 e32, m2, vl=8，用 vwredsum.vs 将 8 个 32 位有符号乘积加宽归约到 64 位写入 v3[63:0]
  vsetivli zero, 8, e32, m2, tu, mu
  vwredsum.vs v3, v4, v3

  # 按字节存回整个 16 字节 v3
  vsetivli zero, 16, e8, m1, tu, mu
  vse8.v v3, (a2)
  mv a0, t0
  ret
.size run_baseline_e16, .-run_baseline_e16
.option pop
