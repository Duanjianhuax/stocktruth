<template>
  <div>
    <div class="page-head">
      <h2>采购订单</h2>
      <ZoneBadge zone="erp" domain="采购域" note="在途 = 订了没到，单独一列，绝不混进库存" />
    </div>

    <el-form inline>
      <el-form-item label="状态">
        <el-select v-model="status" clearable placeholder="全部" style="width:170px" @change="load">
          <el-option v-for="s in statuses" :key="s" :label="s" :value="s" />
        </el-select>
      </el-form-item>
      <el-form-item><el-button @click="load">刷新</el-button></el-form-item>
    </el-form>

    <div class="table-wrap">
      <div class="corner-tag">只读 · 来自 ERP</div>
      <el-table :data="list" border size="small" empty-text="暂无采购订单" @row-click="loadDetail">
        <el-table-column label="单号" width="170">
          <template #default="{ row }">{{ row.purchaseOrder.no }}</template>
        </el-table-column>
        <el-table-column label="状态" width="140">
          <template #default="{ row }">{{ row.purchaseOrder.status }}</template>
        </el-table-column>
        <el-table-column label="金额" width="120" align="right">
          <template #default="{ row }">{{ row.purchaseOrder.totalAmount }}</template>
        </el-table-column>
        <el-table-column label="在途（计算值）" width="150" align="right">
          <template #default="{ row }"><strong class="intransit">{{ row.inTransitQty }}</strong></template>
        </el-table-column>
        <el-table-column label="确认时间" width="180">
          <template #default="{ row }">{{ row.purchaseOrder.confirmedAt || '—' }}</template>
        </el-table-column>
      </el-table>
    </div>

    <h3 class="form-title">直接建单（不经申请单）</h3>
    <div class="table-wrap">
      <div class="corner-tag">填写 · 写入走表单</div>
      <el-table :data="draft.lines" border size="small">
        <el-table-column label="SKU" width="180">
          <template #default="{ row }">
            <el-select v-model="row.skuId" placeholder="SKU" style="width:100%">
              <el-option v-for="s in skus" :key="s.id" :label="s.name" :value="s.id" />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="数量" width="120">
          <template #default="{ row }"><el-input-number v-model="row.qty" :min="1" size="small" style="width:100%" /></template>
        </el-table-column>
        <el-table-column label="单价" width="130">
          <template #default="{ row }"><el-input-number v-model="row.unitPrice" :min="0" :precision="2" size="small" style="width:100%" /></template>
        </el-table-column>
        <el-table-column width="70">
          <template #default="{ $index }"><el-button link type="danger" @click="draft.lines.splice($index,1)">删除</el-button></template>
        </el-table-column>
      </el-table>
    </div>
    <el-form inline style="margin-top:12px">
      <el-form-item label="供应商">
        <el-select v-model="draft.supplierId" style="width:150px">
          <el-option v-for="s in suppliers" :key="s.id" :label="s.name" :value="s.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="仓库">
        <el-select v-model="draft.warehouseId" style="width:150px">
          <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="预计到货">
        <el-date-picker v-model="draft.expectedDate" value-format="YYYY-MM-DD" type="date" />
      </el-form-item>
      <el-form-item><el-button @click="addLine">+ 加一行</el-button></el-form-item>
      <el-form-item><el-input v-model="idemKey" placeholder="X-Idem-Key" style="width:200px" /></el-form-item>
      <el-form-item><el-button type="primary" @click="create">建单</el-button></el-form-item>
    </el-form>

    <template v-if="detail">
      <h3 class="form-title">
        订单 {{ detail.purchaseOrder.no }} · {{ detail.purchaseOrder.status }}
        <span class="order-intransit">在途合计 {{ detail.inTransitQty }}</span>
      </h3>
      <div class="hint">订购 / 已收 / 在途 三个数分列展示——在途不是库存。</div>
      <el-table :data="detail.lines" border size="small">
        <el-table-column prop="skuId" label="SKU ID" width="90" />
        <el-table-column prop="qty" label="订购" width="100" align="right" />
        <el-table-column prop="receivedQty" label="已收" width="100" align="right" />
        <el-table-column label="在途" width="100" align="right">
          <template #default="{ row }"><span class="intransit">{{ row.inTransitQty }}</span></template>
        </el-table-column>
        <el-table-column prop="unitPrice" label="单价" width="100" align="right" />
        <el-table-column prop="amount" label="金额" width="120" align="right" />
      </el-table>
      <div style="margin-top:12px">
        <el-button type="primary" :disabled="detail.purchaseOrder.status !== 'DRAFT'" @click="confirm">确认订单</el-button>
        <el-button :disabled="detail.purchaseOrder.status !== 'DRAFT'" @click="cancel">取消</el-button>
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
      list: [] as any[], skus: [] as any[], suppliers: [] as any[], warehouses: [] as any[], status: '' as string,
      statuses: ['DRAFT', 'CONFIRMED', 'PARTIAL_RECEIVED', 'RECEIVED', 'CANCELLED'],
      draft: { supplierId: null, warehouseId: null, expectedDate: '', lines: [{ skuId: null, qty: 1, unitPrice: 0 }] } as any,
      idemKey: 'po-' + Date.now(), detail: null as any
    }
  },
  methods: {
    addLine() { this.draft.lines.push({ skuId: null, qty: 1, unitPrice: 0 }) },
    async load() {
      const p: any = {}
      if (this.status) p.status = this.status
      this.list = await http.get('/erp/purchase-orders', { params: p })
    },
    async create() {
      try {
        const d = await http.post('/erp/purchase-orders', this.draft, { headers: { 'X-Idem-Key': this.idemKey } })
        ElMessage.success('订单已建：' + d.purchaseOrder.no)
        this.idemKey = 'po-' + Date.now()
        this.load()
        this.applyDetail(d)
      } catch (e: any) { ElMessage.error(e.message) }
    },
    async loadDetail(row: any) { this.applyDetail(await http.get(`/erp/purchase-orders/${row.purchaseOrder.no}`)) },
    applyDetail(d: any) { this.detail = d },
    async confirm() {
      try {
        const d = await http.post(`/erp/purchase-orders/${this.detail.purchaseOrder.no}/confirm`,
          {}, { headers: { 'X-Idem-Key': 'poc-' + this.detail.purchaseOrder.no } })
        ElMessage.success('订单已确认')
        this.applyDetail(d); this.load()
      } catch (e: any) { ElMessage.error(e.message) }
    },
    async cancel() {
      try {
        const d = await http.post(`/erp/purchase-orders/${this.detail.purchaseOrder.no}/cancel`)
        ElMessage.success('订单已取消')
        this.applyDetail(d); this.load()
      } catch (e: any) { ElMessage.error(e.message) }
    }
  },
  async mounted() {
    this.skus = await http.get('/erp/skus')
    this.suppliers = await http.get('/erp/suppliers')
    this.warehouses = await http.get('/erp/warehouses')
    this.load()
  }
}
</script>

<style scoped>
.form-title { font-size: 15px; color: var(--muted); margin: 20px 0 12px; }
.hint { color: var(--muted); font-size: 13px; margin: 8px 0; }
.intransit { color: var(--oms); font-weight: 700; }
.order-intransit { margin-left: 12px; color: var(--oms); font-weight: 700; }
</style>
