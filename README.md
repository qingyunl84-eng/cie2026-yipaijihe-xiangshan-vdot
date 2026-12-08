# 香山 vdot.vv 自定义点积指令

2026 CIE 全国 RISC-V 高水平创新及应用大赛 · 香山赛道
**团队：一拍即合**

在香山昆明湖 V2 的向量乘法单元上实现固定八元素的有符号点积指令 `vdot.vv`，
完成 RTL 与 NEMU 的协同仿真验证，并与标准 RVV 指令组合做延迟对比。

选拔赛在初赛 `e8`（`VLEN=128`）基础上扩展到 `e8`/`e16` 双精度与 `VLEN=128/256`
双宽度，用 TSMC 28 nm HPC+ 完成四方案 PPA 量化选型，并补齐 `e16` 协同仿真与性能实测。

---

## 一、阶段完成情况

| 阶段 | 内容 | 交付物 |
|---|---|---|
| 阶段一 | 环境部署与验证 | 环境搭建、hello 程序在 RTL 仿真上跑通 |
| 阶段二 | vdot 设计与实现 | 指令语义、微架构、数据通路设计；功能测试；Vivado 单元级时序 |
| 阶段三 | 协同仿真与评估 | NEMU 指令扩展、四轮 difftest、延迟加速比测量 |
| 选拔赛 | 双精度扩展与 ASIC PPA 选型 | `e8`/`e16` 双精度、`VLEN=128/256` 参数化、28 nm 四方案选型、`e16` 协同仿真与实测 |

---

## 二、指令约定

参与点积的项数统一定义为 `N = VLEN / 16`，运行时按 `SEW` 切换精度与写回字段。

```c
// e8：取低 VLEN/2 位，32 位累加
int32_t sum = 0;
for (int i = 0; i < N; i++)
  sum += (int32_t)(int8_t)vs1[i] * (int32_t)(int8_t)vs2[i];

// e16：取完整 VLEN 位，64 位累加
int64_t sum = 0;
for (int i = 0; i < N; i++)
  sum += (int64_t)(int16_t)vs1[i] * (int64_t)(int16_t)vs2[i];
```

| 规格项 | `e8` 模式 | `e16` 模式 |
|---|---|---|
| 源元素与取数范围 | 8 位有符号，取低 `VLEN/2` 位 | 16 位有符号，取完整 `VLEN` 位 |
| 参与项数 `N`（128 / 256） | 8 项 / 16 项 | 8 项 / 16 项 |
| 结果字段 | `vd[31:0]` 32 位补码，其余清零 | `vd[63:0]` 64 位补码，其余清零 |

- 两路源寄存器各取 `N` 个有符号元素，**不累加旧目标值**
- 仅支持 `LMUL=m1`、`vl=N`、`vstart=0`、`vm=1`，其余按非法指令处理
- 编码：OPMVV，`funct6=001110`、`funct3=010`、`opcode=1010111`，初赛与选拔赛一致
- 机器码示例：`.word 0x3a1121d7`（即 `vdot.vv v3, v1, v2`）

`VLEN=128` 下 `e16` 的 8 对极值 `(-32768) × (-32768)` 求和为 `2³³`，超出 34 位有符号上限，
因此归约末端保留 35 位，写回时扩展至 `vd[63:0]`。

汇编器没有该助记符，测试程序用 `.word` 直接发出机器码。

---

## 三、目录结构

```
.
├── docs/                 文档，每份都有 pdf / md / docx 三种格式
│   ├── pdf/
│   ├── md/               含 assets/ 图片
│   └── docx/
├── video/                四个讲解录屏
├── src/
│   ├── patches/          初赛补丁（XiangShan / YunSuan / NEMU）与选拔赛 e16 增量补丁
│   ├── rtl/              选拔赛最终 RTL：VIMacU.scala、VdotReduction.scala
│   ├── ppa/              28 nm 四方案 PPA 评估顶层 VdotPPALab.scala
│   ├── apps/             十一个 nexus-am 测试程序
│   ├── configs/          NEMU 构建配置
│   └── timing/           Vivado 时序测试顶层与约束
├── tools/
│   └── vdot_model.py     独立的点积参考模型，用于生成测试向量、核对机器码
├── scripts/              复现脚本，见第五节
└── logs/
    ├── 协同仿真验证结果.txt
    └── 选拔赛复现结果/    e16 功能、e16 加速比与两项 e8 回归的参考输出
```

`src/rtl/` 下是选拔赛的最终源文件，直接覆盖到香山
`src/main/scala/xiangshan/backend/fu/wrapper/` 即可。
`src/patches/*-e16.patch` 是相对初赛已合入状态的增量 diff，仅供审查对照——
它假设 `VdotReduction.scala` 已抽离存在，叠加到未打初赛补丁的树上会冲突。

---

## 四、环境与基线

复现必须使用下列提交，换版本会导致行号、模块结构和时序结果都对不上。

| 工程 | 基线提交 |
|---|---|
| XiangShan | `16ae9ddcda54fc9a2fddffad73174cf793ac7814` |
| YunSuan（香山的 yunsuan 子模块） | `cadd3c2f43096e253d61296b33ac697be8354e29` |
| NEMU | `53bcb5686f8fd05248ae98546b7dc04bdca1bbb0` |
| nexus-am | `086a238062fdfb3281b745a537b361983d0154b5` |

工具链：`riscv64-linux-gnu-gcc` 11.4.0、Verilator 5.048、Java 21。
时序测试使用 Vivado 2023.1，器件 `xc7a100tcsg324-1`。

环境变量：

```bash
export AM_HOME=$HOME/xs-env/nexus-am
export NEMU_HOME=$HOME/xs-env/NEMU
export NOOP_HOME=$HOME/xs-env/XiangShan
```

---

## 五、复现

脚本按顺序执行即可。前两步只做一次，其余可重复。
第 1～4 步复现初赛 `e8` 结果，第 5 步复现选拔赛 `e16` 结果。

```bash
# 1. 打补丁（要求源码处于上表的基线提交）
bash scripts/01-apply-patches.sh

# 2. 编译 NEMU 参考模型与 RTL 仿真器（emu 单核构建约 30 分钟以上）
bash scripts/02-build-nemu-emu.sh

# 3. 四轮协同仿真，约 4~6 分钟
bash scripts/03-run-cosim.sh

# 4. 延迟测量
bash scripts/04-run-bench.sh

# 5. 选拔赛 e16 协同仿真与加速比（需先完成下面的 RTL/NEMU 升级并重编 emu）
bash scripts/05-run-e16.sh
```

第 5 步之前要把源码升级到选拔赛版本：

```bash
# 覆盖最终 RTL（两个文件）
cp src/rtl/VIMacU.scala src/rtl/VdotReduction.scala \
   "$NOOP_HOME"/src/main/scala/xiangshan/backend/fu/wrapper/

# 应用 NEMU e16 增量补丁（在初赛补丁之上）
git -C "$NEMU_HOME" apply /path/to/repo/src/patches/nemu-vdot-e16.patch

# 重编 NEMU 参考库与香山 emu
make -C "$NEMU_HOME" -j4
make -C "$NOOP_HOME" -j4 emu
```

第三步的四个测试覆盖：vdot 正例、vdot 边界（8 个用例）、基线组合（5 个用例）、
双实现一致性。通过时每轮都以 `Difftest enabled` 开始、`HIT GOOD TRAP` 结束。

第四步不加 `--diff`：闭环测量函数会覆写 `v3`，输出是垃圾值，开 difftest 会误报失配。
功能正确性由第三步保证。

第五步两个程序都可以加 `--diff`：`e16-perf` 的依赖链不覆写 `v3`，功能与性能一次跑完。

---

## 六、主要结果

### 功能（RTL + NEMU 协同仿真）

| 轮次 | 覆盖 | 结果 |
|---|---|---|
| 一 | vdot 正例，和值 492，高位清零 | PASS |
| 二 | 零、极值、正负抵消等 8 个边界用例 | 8/8 PASS |
| 三 | 标准 RVV 基线组合，5 个用例 | 5/5 PASS |
| 四 | 两种实现输出一致 | PASS |

### 延迟（天然 RAW 依赖链，单条指令从操作数就绪到结果可用）

| 模式 | 标准 RVV 指令组合（基线） | `vdot.vv` 专用指令 | 加速比 |
|---|---|---|---|
| `e8` | 20.81 拍 | 6.72 拍 | 3.09 倍 |
| `e16` | 28.83 拍 | 6.72 拍 | 4.29 倍 |

`e16` 的 8 个 32 位乘积跨 `(v4, v5)` 两个物理寄存器（`m2`），标准路径要 `vwmul.vv` 后
切到 `e32, m2` 做 `vwredsum.vs`，基线因此升到 28.83 拍；`vdot.vv` 单条指令完成乘法、
归约与 64 位写回，仍是 6.72 拍，未引入额外流水级。两组数据均用保留清零的搬运闭环
独立交叉核对，偏差 `0.7%` / `0.76%`。

延迟定义采用体系结构通用口径：从输入操作数就绪，到结果可被后续指令使用所需的周期数。
取指、译码、重命名、提交不计入，这些阶段在稳态下被流水线重叠。
详细分解与交叉验证见 `docs/` 中的性能分析报告。

### 选拔赛 e16 功能验证

新增 `stage3-vdot-e16-test`，在启用 Difftest 下对 `vdot.vv`、标准 RVV `e16` 基线与标量 C
做三方对照，并预填输出缓冲（`0xa5`/`0x5a`）逐字节核对高 64 位清零。
8 组用例（含 `±8.59×10⁹` 超 32 位极值）全部 PASS，初赛 `e8` 正例、8 组边界与
`vmul.vv` 回归均保持 PASS。

### 28 nm PPA 四方案选型

TSMC 28 nm HPC+（`tcbn28hpcplusbwp30p140`）、1.0 ns 目标周期，Synopsys DC 综合、
Cadence Innovus 布局布线（启用 OCV 与 QRC 寄生参数），对 A～D 四种归约结构 ×
`VLEN=128/256` 共八个设计点做对比。整核交付宽度 `VLEN=128` 下方案 A 结果：

| 指标 | 方案 A | 次优方案 C | 优势 |
|---|---|---|---|
| 布线后总面积 | 10054.17 μm² | 10140.98 μm² | 低 0.86% |
| 归约＋顶层面积 | 1638.63 μm² | 1722.8 μm² | 低 4.89% |
| 总功耗 | 12.1253 mW | 12.2233 mW | 最低 |
| Setup / Hold | +0.001 ns / 0.0 ns | — | 1.0 ns 收敛 |

方案 A 为 `e8`、`e16` 各一棵逐级加宽二叉树、树后选择，被选定为实现结构。
完整八点数据见 `docs/` 中的补充报告。上述数据来自独立评估顶层，
不直接等同于整核时序签核。

### 单元级时序（初赛，Artix-7 FPGA）

Vivado 2023.1，10 ns 时钟约束，器件 `xc7a100tcsg324-1`，布线后：

- WNS = +1.973 ns，TNS = 0，失败端点 0
- 关键路径：`walOut_r_reg[97]` → `dot_reg[31]`，数据路径 7.452 ns，10 级逻辑

这是单元级证据，不等同于完整 SoC 的时序收敛或频率签核。

---

## 七、文档与视频

`docs/` 下九份文档，每份都有 `pdf`、`md`、`docx` 三种格式：

| 文档 | 内容 |
|---|---|
| 第一阶段-环境部署与验证操作日志 | 从零搭建 xs-env 到 hello 跑通，含每步验证命令（刘赟康、王朋志各一份） |
| 第一阶段_向量加法指令执行过程文档 | 向量加法在香山上的执行过程 |
| 第二阶段_vdot.vv 设计文档 | 指令语义、微架构设计、数据通路 |
| 第二阶段-vdot.vv基础测试报告 | 功能测试与 Vivado 时序 |
| 第三阶段_协同仿真文档 | NEMU 扩展与四轮 difftest |
| 第三阶段-性能分析报告 | 三个时间尺度、测量方法迭代与 `e8`/`e16` 加速比 |
| 补充报告-vdot.vv四方案PPA对比与选型 | 28 nm 八设计点综合与布线数据、方案 A 选型依据 |
| 选拔赛更新说明文档 | 相对初赛的核心更新汇总，建议先读这份 |

`video/` 下四个录屏：

| 视频 | 内容 |
|---|---|
| 阶段二-vdot设计与实现.mp4 | 设计思路与源码讲解 |
| 阶段三-波形分析.mp4 | RTL 波形与数据通路观测 |
| 阶段三-性能分析.mp4 | 测量方法演进与加速比分析 |
| 选拔赛-答辩讲解.mp4 | 选拔赛答辩 PPT 逐页讲解（7 分 16 秒） |

波形文件（`.fst`）体积较大未入库，如需查看可另行提供。
