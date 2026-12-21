<template>
  <div class="brand">
    <svg width="38" height="38" viewBox="0 0 40 40" fill="none" aria-hidden="true">
      <rect width="40" height="40" rx="12" fill="#1d6f5d" />
      <path d="M7 14v13q6-1 12 4V18q-5-5-12-4Zm26 0v13q-6-1-12 4V18q5-5 12-4Z" fill="#ffffff" />
      <circle cx="20" cy="9.5" r="3.4" fill="#ea6b35" />
    </svg>
    <span class="brand-name">一体化教学平台</span>
  </div>
</template>

<style scoped>
.brand {
  display: inline-flex;
  align-items: center;
  gap: 11px;
  color: #113a36;
  font-size: 19px;
  font-weight: 750;
  letter-spacing: .03em;
  white-space: nowrap;
}
.brand svg { flex-shrink: 0; box-shadow: 0 4px 12px #1d6f5d29; border-radius: 12px; }
@media (max-width: 600px) {
  .brand { gap: 8px; font-size: 16.5px; }
  svg { width: 32px; height: 32px; }
}
</style>
