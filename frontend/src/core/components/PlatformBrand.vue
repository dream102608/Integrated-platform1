<template>
  <div class="brand">
    <svg width="38" height="38" viewBox="0 0 40 40" fill="none" aria-hidden="true">
      <rect width="40" height="40" rx="11" fill="#09665e" />
      <path d="M7 13v14q6-1 12 4V17q-5-5-12-4Zm26 0v14q-6-1-12 4V17q5-5 12-4Z" fill="white" />
      <path d="m20 6 4 4-4 4-4-4z" fill="#fac767" />
    </svg>
    一体化教学平台
  </div>
</template>

<style scoped>
.brand {
  display: flex;
  align-items: center;
  gap: 12px;
  color: #123f3e;
  font-size: 20px;
  font-weight: 700;
  letter-spacing: .04em;
  white-space: nowrap;
}
@media (max-width: 600px) {
  .brand { gap: 8px; font-size: 17px; }
  svg { width: 32px; }
}
</style>
