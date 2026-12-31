<template>
  <div class="placeholder">
    <ZoneBadge zone="oms" domain="订单域" note="店铺 · 订单池 · 售后" />
    <div class="big">P4 开放</div>
    <p class="hint">这里将来是 OMS 服务（独立库，不含任何库存数字）。P1 阶段仅占位。</p>
  </div>
</template>

<script lang="ts" setup>
import ZoneBadge from '../../shared/ZoneBadge.vue'
</script>

<style scoped>
.placeholder { text-align: center; padding: 80px 20px; }
.big { font-size: 42px; font-weight: 800; color: var(--oms); margin: 24px 0 12px; }
.hint { color: var(--muted); max-width: 460px; margin: 0 auto; line-height: 1.7; }
</style>
