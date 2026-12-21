<script setup>
import { nextTick, ref } from 'vue'
import { Printer } from '@element-plus/icons-vue'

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
  <div v-if="record.certificateNo" class="proof-card">
    <div class="proof-seal" aria-hidden="true">
      <svg width="36" height="36" viewBox="0 0 36 36" fill="none">
        <circle cx="18" cy="18" r="16" fill="#fff6e2" stroke="#ea6b35" stroke-width="1.5" stroke-dasharray="3 2" />
        <circle cx="18" cy="18" r="11" fill="#1d6f5d" />
        <path d="m13.5 18 3 3 6-6" stroke="#ffffff" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" />
      </svg>
    </div>
    <div class="proof-info">
      <div class="proof-top">
        <span class="badge success">已获得 {{ record.awardedHours }} 小时</span>
        <span class="proof-no">证书编号：{{ record.certificateNo }}</span>
      </div>
      <p class="proof-meta">发放日期：{{ record.issuedAt?.slice(0, 10) }}</p>
    </div>
    <el-button plain type="primary" :icon="Printer" class="proof-btn" @click="print">打印证明 / 另存 PDF</el-button>
    <Teleport to="body">
      <section v-if="printing" class="award-proof">
        <header class="cert-header">
          <svg width="46" height="46" viewBox="0 0 46 46" fill="none" aria-hidden="true">
            <circle cx="23" cy="23" r="20" stroke="#1d6f5d" stroke-width="2" stroke-dasharray="4 2" />
            <circle cx="23" cy="23" r="15" fill="#1d6f5d" />
            <path d="m17 23 4 4 8-8" stroke="#ffffff" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round" />
          </svg>
          <p class="cert-issuer">一体化教学平台 · {{ record.certificateNo }}</p>
        </header>
        <h1>{{ kind }}完成证明</h1>
        <p class="cert-body">
          兹证明 <strong>{{ record.studentName }}</strong> 已完成「<strong>{{ title }}</strong>」，获得公益时长
          <strong>{{ record.awardedHours }}</strong> 小时。
        </p>
        <p class="cert-footer">发放日期：{{ record.issuedAt.slice(0, 10) }}</p>
      </section>
    </Teleport>
  </div>
</template>

<style>
.proof-card {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
  margin: 14px 0;
  padding: 14px 16px;
  border-radius: 14px;
  background: linear-gradient(125deg, #f3faf7, #fff9ef);
  border: 1px solid #d4e8e0;
}
.proof-seal { flex-shrink: 0; display: grid; place-items: center; }
.proof-info { flex: 1; min-width: 180px; }
.proof-top { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.proof-no { font-size: 13px; color: var(--subtle); font-family: ui-monospace, SFMono-Regular, Menlo, monospace; }
.proof-meta { margin-top: 4px; font-size: 12.5px; color: var(--subtle); }
.proof-btn { border-radius: 10px; }

.award-proof { display: none; }
@media print {
  body:has(.award-proof) > :not(.award-proof) { display: none !important; }
  .award-proof {
    display: block;
    padding: 22mm 20mm;
    border: 5px double #1d6f5d;
    outline: 1px solid #ea6b35;
    outline-offset: -10px;
    font-size: 15pt;
    line-height: 1.8;
    color: #162926;
    overflow-wrap: anywhere;
  }
  .cert-header { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
  .cert-issuer { font-size: 11pt; color: #556965; }
  .award-proof h1 { text-align: center; margin: 18mm auto 14mm; font-size: 24pt; letter-spacing: .12em; color: #1d6f5d; }
  .cert-body { text-indent: 2em; font-size: 15pt; }
  .cert-footer { text-align: right; margin-top: 20mm; font-size: 13pt; color: #3a4f4c; }
}
</style>
