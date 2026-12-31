<template>
  <div>
    <div class="page-head">
      <h2>收货质检</h2>
      <ZoneBadge zone="erp" domain="收货域" note="待检不进可用量；判合格才转可用，各留两条流水" />
    </div>

    <!-- 建到货通知 / 收货 -->
    <h3 class="sec">建到货通知 / 收货入库</h3>
    <el-form inline>
      <el-form-item label="采购订单">
        <el-select v-model="recv.orderNo" placeholder="选订单" style="width:220px" @change="loadOrder">
          <el-option v-for="o in confirmedOrders" :key="o.no" :label="o.no" :value="o.no" />
        </el-select>
      </el-form-item>
      <el-form-item label="仓库">
        <el-select v-model="recv.warehouseId" style="width:150px">
          <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-input v-model="recv.asnNo" placeholder="ASN 号（可选）" style="width:170px" />
      </el-form-item>
    </el-form>

    <div v-if="recv.lines.length" class="table-wrap">
      <div class="corner-tag">填写 · 写入走表单 · 每条按批次收</div>
      <el-table :data="recv.lines" border size="small">
        <el-table-column prop="skuId" label="SKU ID" width="80" />
        <el-table-column prop="orderedQty" label="订购" width="80" align="right" />
        <el-table-column prop="receivedQty" label="已收" width="80" align="right" />
        <el-table-column label="本次收货" width="130">
          <template #default="{ row }"><el-input-number v-model="row.qty" :min="0" size="small" style="width:100%" /></template>
        </el-table-column>
        <el-table-column label="单价" width="110">
          <template #default="{ row }"><el-input-number v-model="row.unitPrice" :min="0" :precision="2" size="small" style="width:100%" /></template>
        </el-table-column>
        <el-table-column label="批次号" width="120">
          <template #default="{ row }"><el-input v-model="row.batchNo" size="small" /></template>
        </el-table-column>
        <el-table-column label="生产日期" width="150">
          <template #default="{ row }"><el-date-picker v-model="row.productionDate" value-format="YYYY-MM-DD" type="date" size="small" style="width:100%" /></template>
        </el-table-column>
        <el-table-column label="效期" width="150">
          <template #default="{ row }"><el-date-picker v-model="row.expiryDate" value-format="YYYY-MM-DD" type="date" size="small" style="width:100%" /></template>
        </el-table-column>
      </el-table>
    </div>
    <div style="margin-top:12px">
      <el-input v-model="recvIdemKey" placeholder="X-Idem-Key" style="width:220px" />
      <el-button style="margin-left:12px" @click="createAsn" :disabled="!recv.orderNo">建到货通知</el-button>
      <el-button type="primary" style="margin-left:12px" @click="createReceipt" :disabled="!recv.orderNo || !recv.lines.length">收货入库</el-button>
    </div>

    <!-- 待检区 -->
    <h3 class="sec">待检区（/erp/reports/pending-qc）</h3>
    <div class="table-wrap">
      <div class="corner-tag">只读 · 来自 ERP · 过期行标红</div>
      <el-table :data="pending" border size="small" empty-text="待检区为空" :row-class-name="rowClass">
        <el-table-column prop="skuId" label="SKU ID" width="90" />
        <el-table-column prop="batchNo" label="批次" width="120" />
        <el-table-column prop="expiryDate" label="效期" width="130" />
        <el-table-column label="剩余天数" width="110" align="right">
          <template #default="{ row }">
            <span :class="{ expired: row.expired }">{{ row.expired ? '已过期' : row.remainingDays + ' 天' }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="qtyOnHand" label="待检数量" width="120" align="right" />
        <el-table-column prop="unitCost" label="单位成本" width="110" align="right" />
      </el-table>
    </div>

    <!-- 入库单列表 -->
    <h3 class="sec">入库单列表</h3>
    <div class="table-wrap">
      <div class="corner-tag">只读 · 来自 ERP</div>
      <el-table :data="receipts" border size="small" empty-text="暂无入库单" @row-click="loadDetail">
        <el-table-column label="入库单号" width="170">
          <template #default="{ row }">{{ row.receipt.no }}</template>
        </el-table-column>
        <el-table-column label="状态" width="130">
          <template #default="{ row }">{{ row.receipt.status }}</template>
        </el-table-column>
        <el-table-column label="收货人" width="110">
          <template #default="{ row }">{{ row.receipt.receivedBy }}</template>
        </el-table-column>
        <el-table-column label="创建时间" width="180">
          <template #default="{ row }">{{ row.receipt.createdAt }}</template>
        </el-table-column>
        <el-table-column label="明细行数">
          <template #default="{ row }">{{ row.lines.length }}</template>
        </el-table-column>
      </el-table>
    </div>

    <!-- 质检表单 -->
    <template v-if="detail">
      <h3 class="sec">质检判定 · {{ detail.receipt.no }} · {{ detail.receipt.status }}</h3>
      <div class="table-wrap">
        <div class="corner-tag">填写 · 写入走表单 · pass + fail = 收货数</div>
        <el-table :data="qcLines" border size="small">
          <el-table-column prop="skuId" label="SKU ID" width="90" />
          <el-table-column prop="batchNo" label="批次" width="110" />
          <el-table-column prop="expiryDate" label="效期" width="120" />
          <el-table-column prop="qty" label="收货数" width="100" align="right" />
          <el-table-column label="合格数" width="150">
            <template #default="{ row }">
              <el-input-number v-model="row.passQty" :min="0" :max="row.qty" :disabled="isQcDone" size="small" style="width:100%" />
            </template>
          </el-table-column>
          <el-table-column label="不合格数" width="150">
            <template #default="{ row }">
              <el-input-number v-model="row.failQty" :min="0" :max="row.qty" :disabled="isQcDone" size="small" style="width:100%" />
            </template>
          </el-table-column>
          <el-table-column label="校验" width="90">
            <template #default="{ row }">
              <span :class="balanced(row) ? 'ok' : 'bad'">{{ balanced(row) ? '✓' : '≠' }}</span>
            </template>
          </el-table-column>
        </el-table>
      </div>
      <div style="margin-top:12px">
        <el-input v-model="idemKey" placeholder="X-Idem-Key" style="width:240px" />
        <el-button type="primary" style="margin-left:12px"
          :disabled="isQcDone || !allBalanced" @click="submitQc">提交质检</el-button>
        <span v-if="!allBalanced" class="warn">每行 pass + fail 必须等于收货数，否则按钮禁用</span>
      </div>
    </template>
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
      pending: [] as any[], receipts: [] as any[], detail: null as any, qcLines: [] as any[],
      idemKey: 'qc-' + Date.now(),
      orders: [] as any[], warehouses: [] as any[],
      recv: { orderNo: '', warehouseId: null, asnNo: '', lines: [] as any[] },
      recvIdemKey: 'rk-' + Date.now()
    }
  },
  computed: {
    isQcDone(): boolean { return this.detail?.receipt?.status === 'QC_DONE' },
    allBalanced(): boolean { return this.qcLines.length > 0 && this.qcLines.every((l: any) => this.balanced(l)) },
    confirmedOrders(): any[] {
      return this.orders.filter((o: any) => ['CONFIRMED', 'PARTIAL_RECEIVED'].includes(o.purchaseOrder.status))
    }
  },
  methods: {
    rowClass({ row }: any) { return row.expired ? 'expired-row' : '' },
    balanced(row: any) {
      return Number(row.passQty) + Number(row.failQty) === Number(row.qty)
    },
    async loadOrders() { this.orders = await http.get('/erp/purchase-orders') },
    async loadOrder(no: string) {
      const d = await http.get(`/erp/purchase-orders/${no}`)
      this.recv.lines = d.lines
        .filter((l: any) => Number(l.inTransitQty) > 0)
        .map((l: any) => ({
          orderLineId: l.id, skuId: l.skuId, orderedQty: Number(l.qty),
          receivedQty: Number(l.receivedQty), qty: Number(l.inTransitQty),
          unitPrice: Number(l.unitPrice), batchNo: '', productionDate: '', expiryDate: ''
        }))
    },
    async createAsn() {
      const lines = this.recv.lines.filter((l: any) => Number(l.qty) > 0)
        .map((l: any) => ({ orderLineId: l.orderLineId, qty: l.qty }))
      try {
        const d = await http.post('/erp/asns', { orderNo: this.recv.orderNo, lines },
          { headers: { 'X-Idem-Key': this.recvIdemKey } })
        ElMessage.success('到货通知已建：' + d.asn.no)
        this.recv.asnNo = d.asn.no
        this.recvIdemKey = 'rk-' + Date.now()
      } catch (e: any) { ElMessage.error(e.message) }
    },
    async createReceipt() {
      const lines = this.recv.lines.filter((l: any) => Number(l.qty) > 0).map((l: any) => ({
        orderLineId: l.orderLineId, qty: l.qty, unitPrice: l.unitPrice,
        batch: { batchNo: l.batchNo, productionDate: l.productionDate, expiryDate: l.expiryDate }
      }))
      if (lines.some((l: any) => !l.batch.batchNo || !l.batch.productionDate || !l.batch.expiryDate)) {
        ElMessage.error('每行批次号/生产日期/效期都要填'); return
      }
      try {
        const body: any = { orderNo: this.recv.orderNo, warehouseId: this.recv.warehouseId, lines }
        if (this.recv.asnNo) body.asnNo = this.recv.asnNo
        const d = await http.post('/erp/receipts', body, { headers: { 'X-Idem-Key': this.recvIdemKey } })
        ElMessage.success('收货成功：' + d.receipt.no + '（待检）')
        this.recvIdemKey = 'rk-' + Date.now()
        this.recv.asnNo = ''
        this.loadPending(); this.loadReceipts(); this.loadOrder(this.recv.orderNo)
      } catch (e: any) { ElMessage.error(e.message) }
    },
    async loadPending() { this.pending = await http.get('/erp/reports/pending-qc') },
    async loadReceipts() { this.receipts = await http.get('/erp/receipts') },
    async loadDetail(row: any) {
      const d = await http.get(`/erp/receipts/${row.receipt.no}`)
      this.detail = d
      this.qcLines = d.lines.map((l: any) => ({ ...l, passQty: Number(l.passQty), failQty: Number(l.failQty) }))
      this.idemKey = 'qc-' + d.receipt.no
    },
    async submitQc() {
      const lines = this.qcLines.map((l: any) => ({ lineId: l.id, passQty: l.passQty, failQty: l.failQty }))
      try {
        const d = await http.post(`/erp/receipts/${this.detail.receipt.no}/qc`, { lines },
          { headers: { 'X-Idem-Key': this.idemKey } })
        ElMessage.success('质检已判定')
        this.detail = d
        this.loadPending(); this.loadReceipts()
      } catch (e: any) { ElMessage.error(e.message) }
    }
  },
  async mounted() {
    this.warehouses = await http.get('/erp/warehouses')
    this.loadOrders()
    this.loadPending()
    this.loadReceipts()
  }
}
</script>

<style scoped>
.sec { font-size: 15px; color: var(--muted); margin: 20px 0 12px; }
.expired { color: #c53030; font-weight: 700; }
.ok { color: #2f855a; font-weight: 700; }
.bad { color: #c53030; font-weight: 700; }
.warn { color: #c53030; font-size: 13px; margin-left: 12px; }
</style>
<style>
.el-table .expired-row { background: #fff5f5 !important; }
</style>
