<template>
  <div>
    <div class="page-head">
      <h2>OMS 订单池</h2>
      <ZoneBadge zone="oms" domain="订单域" note="OMS 订单池 · 独立库 · 不存库存数字" />
    </div>

    <!-- 建单 -->
    <h3 class="sec">建单（DRAFT · 只落 OMS 库）</h3>
    <el-form inline>
      <el-form-item label="店铺">
        <el-select v-model="form.shopCode" placeholder="选店铺" style="width:150px">
          <el-option v-for="s in shops" :key="s.code" :label="s.name" :value="s.code" />
        </el-select>
      </el-form-item>
      <el-form-item label="仓库">
        <el-select v-model="form.warehouseId" placeholder="选仓" style="width:150px">
          <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
        </el-select>
      </el-form-item>
      <el-form-item><el-button :disabled="isReadonly" @click="addLine">+ 行</el-button></el-form-item>
    </el-form>
    <el-table :data="form.lines" border size="small" style="max-width:640px">
      <el-table-column label="SKU" width="220">
        <template #default="{ row }">
          <el-select v-model="row.skuId" placeholder="SKU" style="width:100%">
            <el-option v-for="s in skus" :key="s.id" :label="s.name" :value="s.id" />
          </el-select>
        </template>
      </el-table-column>
      <el-table-column label="数量" width="130">
        <template #default="{ row }"><el-input-number v-model="row.qty" :min="1" size="small" style="width:100%" /></template>
      </el-table-column>
      <el-table-column label="单价" width="130">
        <template #default="{ row }"><el-input-number v-model="row.unitPrice" :min="0" :precision="2" size="small" style="width:100%" /></template>
      </el-table-column>
      <el-table-column width="70">
        <template #default="{ $index }"><el-button link type="danger" :disabled="isReadonly" @click="form.lines.splice($index,1)">删除</el-button></template>
      </el-table-column>
    </el-table>
    <div style="margin-top:12px">
      <span :title="isReadonly ? RO : ''"><el-button type="primary" :disabled="isReadonly" @click="create">建单</el-button></span>
    </div>

    <!-- 订单列表 -->
    <h3 class="sec">订单池（/oms/orders）</h3>
    <el-form inline>
      <el-form-item label="状态">
        <el-select v-model="statusFilter" clearable placeholder="全部" style="width:180px" @change="load">
          <el-option v-for="s in statuses" :key="s" :label="s" :value="s" />
        </el-select>
      </el-form-item>
      <el-form-item><el-button @click="load">刷新</el-button></el-form-item>
    </el-form>
    <div class="table-wrap">
      <div class="corner-tag">来自 OMS · 独立库 · 库存一律实时问 ERP</div>
      <el-table :data="list" border stripe empty-text="暂无订单">
        <el-table-column label="单号" width="160">
          <template #default="{ row }"><el-link type="primary" @click="openDrawer(row)">{{ row.no }}</el-link></template>
        </el-table-column>
        <el-table-column prop="shopCode" label="店铺" width="90" />
        <el-table-column label="状态" width="140">
          <template #default="{ row }"><span class="pill" :class="row.status.toLowerCase()">{{ row.status }}</span></template>
        </el-table-column>
        <el-table-column prop="erpReservationNo" label="预占号" width="165">
          <template #default="{ row }">{{ row.erpReservationNo || '—' }}</template>
        </el-table-column>
        <el-table-column prop="erpShipmentNo" label="出库号" width="165">
          <template #default="{ row }">{{ row.erpShipmentNo || '—' }}</template>
        </el-table-column>
        <el-table-column prop="totalAmount" label="金额" width="110" align="right" />
        <el-table-column prop="createdAt" label="创建时间" width="185" />
        <el-table-column label="操作" width="300">
          <template #default="{ row }">
            <span :title="isReadonly ? RO : ''">
              <el-button size="small" :disabled="isReadonly || row.status !== 'DRAFT'" @click="act(row, 'submit')">提交</el-button>
            </span>
            <span :title="isReadonly ? RO : ''">
              <el-button size="small" type="warning" plain :disabled="isReadonly || row.status !== 'ALLOCATED'" @click="act(row, 'ship')">发货</el-button>
            </span>
            <span :title="isReadonly ? RO : ''">
              <el-button size="small" type="danger" plain :disabled="isReadonly || !canCancel(row.status)" @click="act(row, 'cancel')">取消</el-button>
            </span>
            <span :title="isReadonly ? RO : ''">
              <el-button size="small" :disabled="isReadonly || !canRetry(row.status)" @click="act(row, 'retry')">重放</el-button>
            </span>
            <span :title="isReadonly ? RO : ''">
              <el-button size="small" type="success" plain :disabled="isReadonly || row.status !== 'SHIPPED'" @click="act(row, 'close')">归档</el-button>
            </span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- 抽屉：行明细 + 交接时间线 -->
    <el-drawer v-model="drawer" title="订单详情 · 交接时间线" size="680px">
      <template v-if="detail">
        <div class="drawer-meta">
          {{ detail.no }} · {{ detail.shopCode }} · <span class="pill" :class="detail.status.toLowerCase()">{{ detail.status }}</span>
          <div class="drawer-sub">
            预占号 {{ detail.erpReservationNo || '—' }} · 出库号 {{ detail.erpShipmentNo || '—' }} · 金额 {{ detail.totalAmount }}
          </div>
        </div>
        <h4 class="dsec">行明细</h4>
        <el-table :data="detail.lines" border size="small">
          <el-table-column prop="lineNo" label="行" width="50" />
          <el-table-column prop="skuId" label="SKU ID" width="90" />
          <el-table-column prop="qty" label="数量" width="100" align="right" />
          <el-table-column prop="unitPrice" label="单价" width="100" align="right" />
          <el-table-column prop="amount" label="金额" width="110" align="right" />
        </el-table>
        <h4 class="dsec">交接台账（每次跨系统调用一行）</h4>
        <el-table :data="handoffs" border size="small" empty-text="尚无跨系统调用">
          <el-table-column prop="target" label="目标" width="130" />
          <el-table-column prop="attempt" label="次" width="45" align="center" />
          <el-table-column label="返回码" width="80" align="center">
            <template #default="{ row }">{{ row.responseCode === null ? '—' : row.responseCode }}</template>
          </el-table-column>
          <el-table-column prop="result" label="结果" width="100" />
          <el-table-column prop="errorCode" label="错误码" width="150">
            <template #default="{ row }">{{ row.errorCode || '—' }}</template>
          </el-table-column>
          <el-table-column prop="costMs" label="耗时ms" width="80" align="right">
            <template #default="{ row }">{{ row.costMs === null ? '—' : row.costMs }}</template>
          </el-table-column>
          <el-table-column prop="createdAt" label="时间" min-width="170" />
        </el-table>
      </template>
    </el-drawer>
  </div>
</template>

<script lang="ts">
import http, { isReadonly, notifyError } from '../../shared/http'
import ZoneBadge from '../../shared/ZoneBadge.vue'
import { ElMessage } from 'element-plus'

const READONLY_TITLE = '演示环境只读'

export default {
  components: { ZoneBadge },
  data() {
    return {
      shops: [] as any[], skus: [] as any[], warehouses: [] as any[], list: [] as any[],
      statusFilter: '' as string,
      statuses: ['DRAFT', 'SUBMITTED', 'AWAITING_STOCK', 'ALLOCATED', 'SHIPPED', 'CLOSED', 'CANCELLED', 'HANDOFF_FAILED'],
      form: { shopCode: null as any, warehouseId: null as any, lines: [{ skuId: null, qty: 1, unitPrice: 0 }] },
      detail: null as any, handoffs: [] as any[], drawer: false,
      RO: READONLY_TITLE
    }
  },
  computed: {
    isReadonly(): boolean { return isReadonly.value }
  },
  methods: {
    canCancel(s: string): boolean { return ['DRAFT', 'SUBMITTED', 'AWAITING_STOCK', 'ALLOCATED'].includes(s) },
    canRetry(s: string): boolean { return ['SUBMITTED', 'AWAITING_STOCK', 'HANDOFF_FAILED'].includes(s) },
    addLine() { this.form.lines.push({ skuId: null, qty: 1, unitPrice: 0 }) },
    async load() {
      const p: any = {}
      if (this.statusFilter) p.status = this.statusFilter
      const r = await http.get('/oms/orders', { params: p })
      this.list = r.items
    },
    async create() {
      try {
        const body = {
          shopCode: this.form.shopCode,
          warehouseId: this.form.warehouseId,
          lines: this.form.lines
        }
        const d = await http.post('/oms/orders', body)
        ElMessage.success('已建单：' + d.no)
        this.form.lines = [{ skuId: null, qty: 1, unitPrice: 0 }]
        await this.load()
      } catch (e: any) { notifyError(e) }
    },
    async act(row: any, action: string) {
      const label: any = { submit: '提交', ship: '发货', cancel: '取消', retry: '重放', close: '归档' }
      try {
        await http.post(`/oms/orders/${row.no}/${action}`)
        ElMessage.success(label[action] + '成功')
        await this.load()
        if (this.drawer && this.detail && this.detail.no === row.no) await this.refreshDetail(row.no)
      } catch (e: any) { notifyError(e) }
    },
    async openDrawer(row: any) {
      await this.refreshDetail(row.no)
      this.drawer = true
    },
    async refreshDetail(no: string) {
      this.detail = await http.get(`/oms/orders/${no}`)
      const h = await http.get('/oms/handoffs', { params: { orderNo: no } })
      this.handoffs = h.items
    }
  },
  async mounted() {
    this.shops = await http.get('/oms/shops')
    this.skus = await http.get('/erp/skus')
    this.warehouses = await http.get('/erp/warehouses')
    await this.load()
  }
}
</script>

<style scoped>
.sec { font-size: 15px; color: var(--muted); margin: 20px 0 12px; }
.pill { display: inline-block; padding: 2px 8px; border-radius: 10px; font-size: 12px; font-weight: 700; background: #edf2f7; color: #4a5568; }
.pill.draft { background: #edf2f7; color: #4a5568; }
.pill.submitted { background: #ebf8ff; color: #2b6cb0; }
.pill.awaiting_stock { background: #fff5f5; color: #c53030; }
.pill.allocated { background: #fffaf0; color: #c05621; }
.pill.shipped { background: #f0fff4; color: #2f855a; }
.pill.closed { background: #edf2f7; color: #4a5568; }
.pill.cancelled { background: #f7fafc; color: #a0aec0; }
.pill.handoff_failed { background: #fff5f5; color: #c53030; }
.drawer-meta { margin-bottom: 12px; color: var(--ink); font-weight: 600; }
.drawer-sub { margin-top: 6px; color: var(--muted); font-weight: 400; font-size: 13px; }
.dsec { font-size: 14px; color: var(--muted); margin: 16px 0 8px; }
</style>
