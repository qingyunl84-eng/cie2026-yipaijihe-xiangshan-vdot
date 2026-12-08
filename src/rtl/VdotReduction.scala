package xiangshan.backend.fu.wrapper

import chisel3._
import chisel3.util.log2Ceil

/** 从非加宽 VIMac64b 的已寄存完整乘积求和。blocks(0) 对应源向量低 64 位。
  *
  * 归约采用平衡有符号二叉树（28nm PPA 评估选出的最优方案 A）：
  * 每层两两相加并用 +& 保留进位位，不引入额外流水级，支持任意 VLEN/SEW 参数化扩展。
  */
object VdotReduction {
  def apply(blocks: Seq[UInt], sew: Int, elements: Int, resultBits: Int, destBits: Int): UInt = {
    require(Set(8, 16, 32, 64).contains(sew), s"unsupported VIMac element width: $sew")
    require(blocks.nonEmpty && blocks.forall(_.getWidth == 128), "expected fullProducts from VIMac64b")
    val elementsPerBlock = 64 / sew
    require(elements > 0 && elements <= blocks.length * elementsPerBlock, "not enough product elements")
    val productBits = 2 * sew
    val sumWidth = productBits + log2Ceil(elements)
    require(resultBits >= sumWidth, "result field would truncate the sum")
    require(destBits >= resultBits, "result field does not fit the destination")

    val products = Vector.tabulate(elements) { i =>
      val block = blocks(i / elementsPerBlock)
      val low = (i % elementsPerBlock) * productBits
      block(low + productBits - 1, low).asSInt
    }
    val dotSum = reduceTree(products, level = 1)
    // 先符号扩展到结果字段，再以零填充目的寄存器其余位。
    dotSum.pad(resultBits).asUInt.pad(destBits)
  }

  /** 平衡有符号加法树：每层两两相加，+& 保留额外一位，无溢且时序/面积最优。 */
  private def reduceTree(terms: Vector[SInt], level: Int): SInt = {
    if (terms.size == 1) terms.head
    else {
      val next = terms.grouped(2).zipWithIndex.map { case (pair, index) =>
        if (pair.size == 1) pair.head
        else (pair.head +& pair(1)).suggestName(s"dotTreeL${level}_${index}")
      }.toVector
      reduceTree(next, level + 1)
    }
  }
}
