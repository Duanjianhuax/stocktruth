<template>
  <div>
    <div class="page-head">
      <h2>盘点</h2>
      <ZoneBadge zone="erp" domain="盘点域" note="差异才落账，每个差异都能点回来源单据" />
    </div>

    <el-form inline>
      <el-form-item label="仓库">
        <el-select v-model="warehouseId" placeholder="选仓库" style="width:160px">
          <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="备注"><el-input v-model="remark" style="width:220px" /></el-form-item>
      <el-form-item><el-button type="primary" @click="create">建盘点单</el-button></el-form-item>
    </el-form>

    <div class="table-wrap" style="margin:12px 0">
      <div class="corner-tag">只读 · 来自 ERP</div>
      <el-table :data="list" border size="small" empty-text="暂无盘点单" @row-click="loadDetail">
        <el-table-column prop="no" label="单号" width="180" />
        <el-table-column prop="status" label="状态" width="120" />
        <el-table-column prop="remark" label="备注" />
        <el-table-column prop="createdBy" label="创建人" width="100" />
        <el-table-column prop="createdAt" label="创建时间" width="180" />
      </el-table>
    </div>

    <template v-if="detail">
      <h3 class="sec">盘点单 {{ detail.stocktake.no }} · {{ detail.stocktake.status }}</h3>
      <div class="table-wrap">
        <div class="corner-tag">填写 · 写入走表单</div>
        <el-table :data="editLines" border size="small">
          <el-table-column prop="skuId" label="SKU ID" width="90" />
          <el-table-column prop="batchId" label="批次 ID" width="90" />
          <el-table-column prop="bookQty" label="账面" width="100" align="right" />
          <el-table-column label="实盘数" width="150">
            <template #default="{ row }">
              <el-input-number v-model="row.actualQty" :min="0" :disabled="isConfirmed" size="small" style="width:100%" />
            </template>
          </el-table-column>
          <el-table-column label="原因码" width="160">
            <template #default="{ row }">
              <el-select v-model="row.reasonCode" :disabled="isConfirmed" size="small" clearable placeholder="选填">
                <el-option v-for="r in reasons" :key="r" :label="r" :value="r" />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="差异" width="100" align="right">
            <template #default="{ row }">
              <span :class="{ neg: diffOf(row) < 0, pos: diffOf(row) > 0 }">{{ diffOf(row) }}</span>
            </template>
          </el-table-column>
        </el-table>
      </div>
      <div style="margin-top:12px">
        <el-button type="primary" :disabled="isConfirmed" @click="confirm">确认盘点</el-button>
      </div>

      <template v-if="isConfirmed">
        <h3 class="sec">差异表</h3>
        <el-table :data="diffLines" border size="small" empty-text="无差异">
          <el-table-column prop="skuId" label="SKU ID" width="90" />
          <el-table-column prop="batchId" label="批次 ID" width="90" />
          <el-table-column prop="bookQty" label="账面" width="100" align="right" />
          <el-table-column prop="actualQty" label="实盘" width="100" align="right" />
          <el-table-column prop="diffQty" label="差异" width="100" align="right" />
          <el-table-column prop="reasonCode" label="原因" width="120" />
          <el-table-column label="ledgerId" width="120">
            <template #default="{ row }">
              <el-button link type="primary" @click="viewTrace(row.ledgerId)">{{ row.ledgerId }}</el-button>
            </template>
          </el-table-column>
        </el-table>
      </template>
    </template>

    <el-dialog v-model="traceDialog" title="来源单据流水归因" width="640px">
      <el-table :data="trace" border size="small">
        <el-table-column prop="id" label="流水ID" width="90" />
        <el-table-column prop="bizType" label="类型" width="140" />
        <el-table-column prop="bizNo" label="来源单据号" width="160" />
        <el-table-column prop="qtyDelta" label="变动" width="90" align="right" />
        <el-table-column prop="qtyAfter" label="结后" width="90" align="right" />
      </el-table>
    </el-dialog>
  </div>
</template>

<script lang="ts">
import http from '../../shared/http'
import ZoneBadge from '../../shared/ZoneBadge.vue'
import { ElMessage } from 'element-plus'

export default {
  components: { ZoneBadge },
  data() {
    return {
      warehouses: [] as any[], list: [] as any[], warehouseId: null as any, remark: '',
      detail: null as any, editLines: [] as any[],
      reasons: ['LOST', 'DAMAGED', 'MISCOUNT', 'OTHER'],
      traceDialog: false, trace: [] as any[]
    }
  },
  computed: {
    isConfirmed(): boolean { return this.detail?.stocktake?.status === 'CONFIRMED' },
    diffLines(): any[] { return this.editLines.filter(l => Number(l.actualQty) - Number(l.bookQty) !== 0) }
  },
  methods: {
    diffOf(row: any) { return (Number(row.actualQty) - Number(row.bookQty)).toFixed(3) },
    async loadList() { this.list = await http.get('/erp/stocktakes') },
    async create() {
      try {
        const d = await http.post('/erp/stocktakes', { warehouseId: this.warehouseId, remark: this.remark })
        ElMessage.success('盘点单已建：' + d.stocktake.no)
        this.applyDetail(d)
        this.loadList()
      } catch (e: any) { ElMessage.error(e.message) }
    },
    async loadDetail(row: any) {
      const d = await http.get(`/erp/stocktakes/${row.no}`)
      this.applyDetail(d)
    },
    applyDetail(d: any) {
      this.detail = d
      this.editLines = d.lines.map((l: any) => ({ ...l, actualQty: Number(l.actualQty) }))
    },
    async confirm() {
      const no = this.detail.stocktake.no
      const lines = this.editLines.map((l: any) => ({ lineId: l.id, actualQty: l.actualQty, reasonCode: l.reasonCode || null }))
      try {
        const d = await http.post(`/erp/stocktakes/${no}/confirm`, { lines })
        ElMessage.success('已确认，生成差异流水 ' + (d.diffs?.length ?? 0) + ' 条')
        this.applyDetail(d)
        this.loadList()
      } catch (e: any) { ElMessage.error(e.message) }
    },
    async viewTrace(ledgerId: number) {
      const line = this.editLines.find((l: any) => l.ledgerId === ledgerId)
      const bizNo = this.detail.stocktake.no
      this.trace = await http.get('/erp/reports/ledger-trace', { params: { bizNo } })
      this.trace = this.trace.filter((t: any) => t.id === ledgerId)
      this.traceDialog = true
    }
  },
  async mounted() {
    this.warehouses = await http.get('/erp/warehouses')
    this.loadList()
  }
}
</script>

<style scoped>
.sec { font-size: 15px; color: var(--muted); margin: 20px 0 12px; }
.neg { color: #c53030; font-weight: 600; }
.pos { color: #2f855a; font-weight: 600; }
</style>
