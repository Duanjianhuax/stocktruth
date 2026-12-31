<template>
  <span class="zone-badge" :class="zone">
    <span class="dot"></span>
    {{ zoneLabel }} · {{ domain }}<span v-if="note" class="note">｜{{ note }}</span>
  </span>
</template>

<script lang="ts" setup>
import { computed } from 'vue'
const props = defineProps<{ zone: 'erp' | 'oms' | 'bridge'; domain: string; note?: string }>()
const zoneLabel = computed(() =>
  props.zone === 'erp' ? 'ERP' : props.zone === 'oms' ? 'OMS' : '交接区'
)
</script>

<style scoped>
.zone-badge {
  display: inline-flex; align-items: center; gap: 6px;
  padding: 3px 12px; border-radius: 14px; font-size: 13px; font-weight: 600;
  border: 1px solid;
}
.zone-badge .note { font-weight: 400; opacity: .8; }
.zone-badge .dot { width: 8px; height: 8px; border-radius: 50%; }
.zone-badge.erp { color: var(--erp); border-color: var(--erp); background: #ebf4ff; }
.zone-badge.erp .dot { background: var(--erp); }
.zone-badge.oms { color: var(--oms); border-color: var(--oms); background: #fff5eb; }
.zone-badge.oms .dot { background: var(--oms); }
.zone-badge.bridge { color: var(--bridge); border-color: var(--bridge); background: #f5f0ff; }
.zone-badge.bridge .dot { background: var(--bridge); }
</style>
