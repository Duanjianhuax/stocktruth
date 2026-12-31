<template>
  <div class="placeholder">
    <ZoneBadge zone="bridge" domain="对接域" note="ERP↔OMS 对账 · 差异归因" />
    <div class="big">P3 开放</div>
    <p class="hint">这里将来放对接与对账（真实 HTTP、日终三单对齐、差异逐笔归因）。P1 阶段仅占位。</p>
  </div>
</template>

<script lang="ts" setup>
import ZoneBadge from '../../shared/ZoneBadge.vue'
</script>

<style scoped>
.placeholder { text-align: center; padding: 80px 20px; }
.big { font-size: 42px; font-weight: 800; color: var(--bridge); margin: 24px 0 12px; }
.hint { color: var(--muted); max-width: 460px; margin: 0 auto; line-height: 1.7; }
</style>
