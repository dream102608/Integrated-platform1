<script setup>
import { nextTick, ref } from 'vue'

const props = defineProps({ record: Object, title: String, kind: String })
const printing = ref(false)

// 发放记录是证明的唯一来源；打印时只将选中的这一份放到页面根部，不夹带其他学生资料。
async function print() {
  if (!props.record.certificateNo) return
  printing.value = true
  await nextTick()
  try { window.print() } finally { printing.value = false }
}
</script>

<template>
  <div v-if="record.certificateNo" class="module-buttons">
    <span class="badge success">已获得 {{ record.awardedHours }} 小时</span>
    <el-button plain type="primary" @click="print">打印证明 / 另存 PDF</el-button>
    <Teleport to="body">
      <section v-if="printing" class="award-proof">
        <p>一体化教学平台 · {{ record.certificateNo }}</p>
        <h1>{{ kind }}完成证明</h1>
        <p>兹证明 {{ record.studentName }} 已完成「{{ title }}」，获得公益时长 {{ record.awardedHours }} 小时。</p>
        <p>发放日期：{{ record.issuedAt.slice(0, 10) }}</p>
      </section>
    </Teleport>
  </div>
</template>

<style>
.award-proof { display: none; }
@media print {
  body:has(.award-proof) > :not(.award-proof) { display: none !important; }
  .award-proof { display: block; padding: 20mm; border: 4px double #0c6b62; font-size: 16pt; overflow-wrap: anywhere; }
  .award-proof h1 { text-align: center; margin: 20mm auto; }
  .award-proof p:last-child { text-align: right; margin-top: 18mm; }
}
</style>
