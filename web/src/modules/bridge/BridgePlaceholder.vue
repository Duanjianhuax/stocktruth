<template>
  <div class="placeholder">
    <ZoneBadge zone="bridge" domain="对接域" note="ERP↔OMS 对账 · 差异归因" />
    <div class="big">P5 开放</div>
    <p class="hint">P5 开放 · 日终三方对齐（OMS 订单 / ERP 出库 / 平台账单）。P4 阶段仅占位。</p>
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
