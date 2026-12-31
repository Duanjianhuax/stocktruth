<template>
  <div>
    <div class="page-head">
      <h2>库存台账</h2>
      <ZoneBadge zone="erp" domain="库存域" note="账面数字的唯一来源，点行看流水账" />
    </div>

    <el-form inline>
      <el-form-item label="SKU">
        <el-select v-model="skuId" clearable placeholder="全部" style="width:160px" @change="load">
          <el-option v-for="s in skus" :key="s.id" :label="s.name" :value="s.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="仓库">
        <el-select v-model="warehouseId" clearable placeholder="全部" style="width:160px" @change="load">
          <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="状态">
        <el-select v-model="status" clearable placeholder="全部" style="width:160px" @change="load">
          <el-option v-for="s in statuses" :key="s" :label="s" :value="s" />
        </el-select>
      </el-form-item>
      <el-form-item><el-button @click="load">刷新</el-button></el-form-item>
    </el-form>

    <div class="table-wrap">
      <div class="corner-tag">只读 · 来自 ERP</div>
      <el-table :data="rows" border stripe empty-text="暂无台账" @row-click="openDrawer">
        <el-table-column prop="skuName" label="SKU" min-width="120" />
        <el-table-column prop="warehouseName" label="仓库" width="110" />
        <el-table-column prop="batchNo" label="批次" width="100" />
        <el-table-column prop="expiryDate" label="效期" width="120" />
        <el-table-column prop="status" label="状态" width="120" />
        <el-table-column prop="qtyOnHand" label="账面" width="90" align="right" />
        <el-table-column prop="qtyLocked" label="锁定" width="90" align="right" />
        <el-table-column label="可用" width="90" align="right">
          <template #default="{ row }"><strong class="avail">{{ row.availableQty }}</strong></template>
        </el-table-column>
        <el-table-column prop="unitCost" label="单位成本" width="100" align="right" />
      </el-table>
    </div>

    <el-drawer v-model="drawer" title="流水账" size="620px">
      <template v-if="currentRow">
        <div class="drawer-meta">
          {{ currentRow.skuName }} · {{ currentRow.warehouseName }} · 批次 {{ currentRow.batchNo }}
          <span class="status-pill">{{ currentRow.status }}</span>
        </div>
        <el-table :data="ledger" border size="small" empty-text="无流水">
          <el-table-column prop="occurredAt" label="时间" width="175" />
          <el-table-column prop="bizType" label="类型" width="130" />
          <el-table-column prop="bizNo" label="单据号" width="150" />
          <el-table-column prop="qtyDelta" label="变动" width="80" align="right" />
          <el-table-column prop="qtyAfter" label="结后数量" width="95" align="right" />
          <el-table-column prop="operator" label="操作人" width="80" />
        </el-table>
      </template>
    </el-drawer>
  </div>
</template>

<script lang="ts">
import http from '../../shared/http'
import ZoneBadge from '../../shared/ZoneBadge.vue'

export default {
  components: { ZoneBadge },
  data() {
    return {
      skus: [] as any[], warehouses: [] as any[], rows: [] as any[], ledger: [] as any[],
      skuId: null as any, warehouseId: null as any, status: '' as string,
      statuses: ['AVAILABLE', 'PENDING_QC', 'LOCKED', 'DEFECTIVE', 'IN_TRANSIT', 'SCRAPPED'],
      drawer: false, currentRow: null as any
    }
  },
  methods: {
    async load() {
      const p: any = {}
      if (this.skuId) p.skuId = this.skuId
      if (this.warehouseId) p.warehouseId = this.warehouseId
      if (this.status) p.status = this.status
      this.rows = await http.get('/erp/inventory', { params: p })
    },
    async openDrawer(row: any) {
      this.currentRow = row
      this.ledger = await http.get(`/erp/inventory/${row.id}/ledger`)
      this.drawer = true
    }
  },
  async mounted() {
    this.skus = await http.get('/erp/skus')
    this.warehouses = await http.get('/erp/warehouses')
    await this.load()
  }
}
</script>

<style scoped>
.drawer-meta { margin-bottom: 12px; color: var(--muted); }
.status-pill { margin-left: 8px; background: #edf2f7; padding: 2px 8px; border-radius: 10px; font-size: 12px; }
.avail { color: var(--erp); }
</style>
