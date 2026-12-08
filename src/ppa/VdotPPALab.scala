package xiangshan.backend.fu.wrapper

import chisel3._
import chisel3.util.{Cat, log2Ceil}
import circt.stage.ChiselStage
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Paths}
import yunsuan.vector.mac.VIMac64b

/** 归约树 PPA 实验台。
  *
  * 目的：在同一顶层结构下（输入寄存 → VIMac64b 块 → 归约树 → 输出寄存），
  * 对四种归约方案在 VLEN=128/256 下做面积与时序对比。
  *
  *   A 分立二叉树：e8、e16 各一棵二叉树，末端 Mux 选结果
  *   B 分立CSA   ：e8、e16 各一棵 CSA，末端 Mux 选结果
  *   C 共享二叉树：树前选乘积，共用一棵 32 位宽二叉树
  *   D 共享CSA   ：树前选乘积，共用一棵 32 位宽 CSA
  *
  * 本文件是独立实验代码，不替换也不修改工程中已有的 VdotReduction / VdotTimingHarness。
  * 所有对象名以 Lab 开头，避免与同包内已有定义冲突。
  */
private object LabArith {

  /** 从 128 位 fullProducts 总线上切出 elements 个有符号乘积。 */
  def products(blocks: Seq[UInt], sew: Int, elements: Int): Vector[SInt] = {
    val perBlock = 64 / sew
    val productBits = 2 * sew
    Vector.tabulate(elements) { i =>
      val block = blocks(i / perBlock)
      val low = (i % perBlock) * productBits
      block(low + productBits - 1, low).asSInt
    }
  }

  /** 二叉求和：每层两两相加，+& 保留额外一位。 */
  def tree(terms: Vector[SInt], level: Int = 1): SInt = {
    if (terms.size == 1) terms.head
    else {
      val next = terms.grouped(2).zipWithIndex.map { case (pair, index) =>
        if (pair.size == 1) pair.head
        else (pair.head +& pair(1)).suggestName(s"labTreeL${level}_${index}")
      }.toVector
      tree(next, level + 1)
    }
  }

  /** 进位保留压缩树：每层三行压成两行，最后两行做一次进位传播加法。 */
  def csa(terms: Vector[SInt]): SInt = {
    val width = terms.head.getWidth + log2Ceil(terms.size)
    val rows = terms.map(_.pad(width).asUInt)
    csaRows(rows, width, level = 1).asSInt
  }

  private def csaRows(rows: Vector[UInt], width: Int, level: Int): UInt = {
    rows.size match {
      case 1 => rows.head
      case 2 => (rows(0) +% rows(1)).suggestName("labCsaFinal")
      case _ =>
        val next = rows.grouped(3).zipWithIndex.flatMap {
          case (Vector(a, b, c), index) =>
            val sum = a ^ b ^ c
            val carry = (((a & b) | (a & c) | (b & c)) << 1)(width - 1, 0)
            sum.suggestName(s"labCsaL${level}_${index}_sum")
            carry.suggestName(s"labCsaL${level}_${index}_carry")
            Vector(sum, carry)
          case (tail, _) => tail // 这一层剩下一项或两项时直接下沉。
        }.toVector
        csaRows(next, width, level + 1)
    }
  }
}

/** 参数化测量顶层。
  *
  * @param vlen   向量长度，128 或 256
  * @param mode   精度模式：e8 只生成 e8 树、e16 只生成 e16 树、both 两棵都生成并 Mux 选择
  * @param scheme A/B/C/D 四种归约方案
  */
class VdotPPAHarness(vlen: Int, mode: String, scheme: String) extends Module {
  require(vlen == 128 || vlen == 256, s"VLEN 只支持 128 或 256，收到 $vlen")
  require(Set("A", "B", "C", "D").contains(scheme), s"未知方案 $scheme")
  require(Set("e8", "e16", "both").contains(mode), s"未知精度模式 $mode")
  require(!(Set("C", "D").contains(scheme) && mode != "both"),
    "共享方案 C/D 只支持 mode=both（共享树天然同时服务两种精度）")

  val elements = vlen / 16
  val useCsa   = scheme == "B" || scheme == "D"
  val shared   = scheme == "C" || scheme == "D"
  val needE8   = mode == "e8" || mode == "both"
  val needE16  = mode == "e16" || mode == "both"

  val io = IO(new Bundle {
    val a      = Input(UInt(vlen.W))
    val b      = Input(UInt(vlen.W))
    val e16    = Input(Bool()) // 精度选择，仅 both / 共享方案使用
    val result = Output(UInt(vlen.W))
  })

  // 输入打一拍，隔离外部组合逻辑。
  val a_q   = RegNext(io.a)
  val b_q   = RegNext(io.b)
  val e16_q = RegNext(io.e16)

  // srcType(2) 为符号位，(1, 0) 为 SEW 编码：4 = 有符号 e8，5 = 有符号 e16。
  val sType: UInt =
    if (mode == "both") Mux(e16_q, 5.U(4.W), 4.U(4.W))
    else if (mode == "e16") 5.U(4.W)
    else 4.U(4.W)

  // 每个 64 位源块一个乘法实例；both/共享时 srcType 动态，一套乘法块同时服务两种精度。
  val blocks = Seq.tabulate(vlen / 64) { i =>
    val mac = Module(new VIMac64b)
    mac.io.fire := true.B
    mac.io.info := 0.U.asTypeOf(mac.io.info)
    mac.io.info.vm := true.B
    mac.io.info.vl := elements.U
    mac.io.srcType(0) := sType
    mac.io.srcType(1) := sType
    mac.io.vdType := sType
    mac.io.vs1 := a_q(64 * i + 63, 64 * i)
    mac.io.vs2 := b_q(64 * i + 63, 64 * i)
    mac.io.oldVd := 0.U
    mac.io.highHalf := false.B
    mac.io.isMacc := false.B
    mac.io.isSub := false.B
    mac.io.widen := false.B
    mac.io.isFixP := false.B
    mac.io.fullProducts
  }

  private def reduceSew(sew: Int): SInt = {
    val terms = LabArith.products(blocks, sew, elements)
    if (useCsa) LabArith.csa(terms) else LabArith.tree(terms)
  }

  private def fmt(sum: SInt, resultBits: Int): UInt =
    sum.pad(resultBits).asUInt.pad(vlen)

  val dotResult: UInt =
    if (shared) {
      // 树前选精度：e8 乘积符号扩到 32 位，与 e16 共用同一套 32 位宽加法器。
      val p8  = LabArith.products(blocks, 8, elements)
      val p16 = LabArith.products(blocks, 16, elements)
      val selected = Vector.tabulate(elements) { i =>
        Mux(e16_q, p16(i), p8(i).pad(32))
      }
      val sum = if (useCsa) LabArith.csa(selected) else LabArith.tree(selected)
      val word   = sum.pad(64).asUInt
      val high32 = Mux(e16_q, word(63, 32), 0.U(32.W))
      Cat(high32, word(31, 0)).pad(vlen)
    } else {
      val r8  = if (needE8) Some(fmt(reduceSew(8), 32)) else None
      val r16 = if (needE16) Some(fmt(reduceSew(16), 64)) else None
      (r8, r16) match {
        case (Some(x), Some(y)) => Mux(e16_q, y, x)
        case (Some(x), None)    => x
        case (None, Some(y))    => y
        case (None, None)       => 0.U(vlen.W)
      }
    }

  // 输出打一拍，形成寄存器到寄存器的测量路径。
  io.result := RegNext(dotResult)
}

/** 一次生成全部实验网表：A/B 各 6 组（2 种 VLEN × 3 种精度模式），C/D 各 2 组。 */
object EmitVdotPPALab {
  def main(args: Array[String]): Unit = {
    val outDir = if (args.nonEmpty) args(0) else "out/vdot-ppa"
    val dir = Files.createDirectories(Paths.get(outDir))

    val combos =
      for {
        scheme <- Seq("A", "B")
        vlen   <- Seq(128, 256)
        mode   <- Seq("e8", "e16", "both")
      } yield (scheme, vlen, mode)

    val sharedCombos =
      for {
        scheme <- Seq("C", "D")
        vlen   <- Seq(128, 256)
      } yield (scheme, vlen, "both")

    val all = combos ++ sharedCombos

    for ((scheme, vlen, mode) <- all) {
      val name = s"VdotPPA_${scheme}_${vlen}_${mode}"
      val rtl = ChiselStage.emitSystemVerilog(
        new VdotPPAHarness(vlen, mode, scheme),
        firtoolOpts = Array(
          "-disable-all-randomization",
          "-strip-debug-info",
          "-lowering-options=disallowLocalVariables,disallowPackedArrays"
        )
      )
      val file = dir.resolve(s"$name.sv")
      Files.write(file, rtl.getBytes(StandardCharsets.UTF_8))
      println(s"emitted: $file")
    }
    println(s"total: ${all.size} designs")
  }
}
