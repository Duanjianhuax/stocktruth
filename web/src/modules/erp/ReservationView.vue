<template>
  <div>
    <div class="page-head">
      <h2>预占</h2>
      <ZoneBadge zone="erp" domain="预占域" note="FEFO 选批 + 全有或全无；整单锁、整单放；到期未确认自动释放" />
    </div>

    <!-- 建预占：先 FEFO 预演，再下单 -->
    <h3 class="sec">建预占 · 先看 FEFO 预演</h3>
    <el-form inline>
      <el-form-item label="SKU">
        <el-select v-model="form.skuId" placeholder="选 SKU" style="width:170px" @change="plan">
          <el-option v-for="s in skus" :key="s.id" :label="s.name" :value="s.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="仓库">
        <el-select v-model="form.warehouseId" placeholder="选仓" style="width:150px" @change="plan">
          <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="数量">
        <el-input-number v-model="form.qty" :min="1" style="width:130px" @change="plan" />
      </el-form-item>
      <el-form-item label="TTL(秒)">
        <el-input-number v-model="form.ttlSeconds" :min="1" :max="86400" style="width:130px" />
      </el-form-item>
      <el-form-item>
        <el-button @click="plan" :disabled="!canPlan">预演</el-button>
        <span :title="isReadonly ? RO : ''"><el-button type="primary" @click="create" :disabled="!canCreate || isReadonly">建预占</el-button></span>
      </el-form-item>
    </el-form>

    <!-- FEFO 预演结果 + 过期可用警告 -->
    <div v-if="planResult" class="plan-box">
      <div class="plan-head">
        <span>FEFO 预演（只读，不占锁）</span>
        <el-tag v-if="planResult.satisfiable" type="success">可满足</el-tag>
        <el-tag v-else type="danger">不可满足 · 缺 {{ planResult.shortage }}</el-tag>
      </div>
      <el-table :data="planResult.lines" border size="small" empty-text="无可用批次">
        <el-table-column prop="seq" label="序" width="60" />
        <el-table-column prop="batchNo" label="批次" width="120" />
        <el-table-column prop="expiryDate" label="效期(FEFO)" width="130" />
        <el-table-column prop="qty" label="拟扣数量" width="110" align="right" />
        <el-table-column prop="inventoryId" label="台账行" width="100" />
      </el-table>
      <el-alert v-if="Number(planResult.expiredAvailableQty) > 0" type="error" :closable="false"
        style="margin-top:8px"
        :title="`过期仍挂可用的量：${planResult.expiredAvailableQty}（账实差异信号，过期批次从不进候选）`" />
    </div>

    <div style="margin-top:12px">
      <el-input v-model="idemKey" placeholder="X-Idem-Key" style="width:220px" />
      <span class="hint">同一 key 重复提交回放首单，不重复锁</span>
    </div>

    <!-- 预占单列表 -->
    <h3 class="sec">预占单（/erp/reservations）</h3>
    <div class="table-wrap">
      <div class="corner-tag">只读 · 来自 ERP · 行内可确认 / 释放 / 发货</div>
      <el-table :data="list" border stripe empty-text="暂无预占单">
        <el-table-column prop="no" label="单号" width="170" />
        <el-table-column prop="skuId" label="SKU ID" width="90" />
        <el-table-column prop="warehouseId" label="仓 ID" width="80" />
        <el-table-column prop="qty" label="数量" width="90" align="right" />
        <el-table-column label="状态" width="120">
          <template #default="{ row }">
            <span class="pill" :class="row.status.toLowerCase()">{{ row.status }}</span>
            <span v-if="row.releaseReason" class="reason">·{{ row.releaseReason }}</span>
          </template>
        </el-table-column>
        <el-table-column label="到期倒计时" width="150">
          <template #default="{ row }">
            <span v-if="row.status === 'CREATED'" :class="{ urgent: countdown(row.expiresAt).urgent }">
              {{ countdown(row.expiresAt).text }}
            </span>
            <span v-else class="muted">{{ row.expiresAt }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="expiresAt" label="到期时间" width="180" />
        <el-table-column label="操作" width="240">
          <template #default="{ row }">
            <span :title="isReadonly ? RO : ''">
              <el-button size="small" :disabled="isReadonly || row.status !== 'CREATED'" @click="commit(row)">确认</el-button>
            </span>
            <span :title="isReadonly ? RO : ''">
              <el-button size="small" type="danger" plain
                :disabled="isReadonly || !['CREATED','COMMITTED'].includes(row.status)" @click="release(row)">释放</el-button>
            </span>
            <span :title="isReadonly ? RO : ''">
              <el-button size="small" type="warning" plain
                :disabled="isReadonly || row.status !== 'COMMITTED'" @click="ship(row)">发货</el-button>
            </span>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>

<script lang="ts">
import { defineComponent } from 'vue'
import http, { isReadonly as readonlyState, notifyError } from '../../shared/http'
import ZoneBadge from '../../shared/ZoneBadge.vue'
import { ElMessage } from 'element-plus'

const READONLY_TITLE = '演示环境只读'

export default defineComponent({
  components: { ZoneBadge },
  data() {
    return {
      skus: [] as any[], warehouses: [] as any[], list: [] as any[],
      form: { skuId: null as any, warehouseId: null as any, qty: 10, ttlSeconds: 900 },
      planResult: null as any,
      idemKey: 'rsv-' + Date.now(),
      tick: 0,
      timer: 0 as any,
      RO: READONLY_TITLE
    }
  },
  computed: {
    isReadonly(): boolean { return readonlyState.value },
    canPlan(): boolean { return !!(this.form.skuId && this.form.warehouseId && Number(this.form.qty) > 0) },
    canCreate(): boolean { return this.canPlan && !!this.planResult?.satisfiable }
  },
  methods: {
    countdown(expiresAt: string): { text: string; urgent: boolean } {
      void this.tick // 依赖 tick 触发重算
      const ms = new Date(expiresAt).getTime() - Date.now()
      if (ms <= 0) return { text: '已到期', urgent: true }
      const s = Math.floor(ms / 1000)
      const m = Math.floor(s / 60), r = s % 60
      return { text: `剩 ${m}分${r}秒`, urgent: ms < 60000 }
    },
    async plan() {
      if (!this.canPlan) { this.planResult = null; return }
      try {
        this.planResult = await http.get('/erp/reports/fefo-plan', {
          params: { skuId: this.form.skuId, warehouseId: this.form.warehouseId, qty: this.form.qty }
        })
      } catch (e: any) { notifyError(e) }
    },
    async create() {
      try {
        const body = { ...this.form, channel: 'MANUAL' }
        const d = await http.post('/erp/reservations', body, { headers: { 'X-Idem-Key': this.idemKey } })
        ElMessage.success('已建预占：' + d.no)
        this.idemKey = 'rsv-' + Date.now()
        await this.load(); await this.plan()
      } catch (e: any) { notifyError(e) }
    },
    async commit(row: any) {
      try {
        await http.post(`/erp/reservations/${row.no}/commit`, {},
          { headers: { 'X-Idem-Key': 'commit-' + row.no } })
        ElMessage.success('已确认'); await this.load()
      } catch (e: any) { notifyError(e) }
    },
    async release(row: any) {
      try {
        await http.delete(`/erp/reservations/${row.no}`,
          { headers: { 'X-Idem-Key': 'rel-' + row.no } })
        ElMessage.success('已释放'); await this.load(); await this.plan()
      } catch (e: any) { notifyError(e) }
    },
    async ship(row: any) {
      try {
        await http.post(`/erp/reservations/${row.no}/shipped`, {},
          { headers: { 'X-Idem-Key': 'ship-' + row.no } })
        ElMessage.success('已发货'); await this.load(); await this.plan()
      } catch (e: any) { notifyError(e) }
    },
    async load() { this.list = await http.get('/erp/reservations') }
  },
  async mounted() {
    this.skus = await http.get('/erp/skus')
    this.warehouses = await http.get('/erp/warehouses')
    await this.load()
    this.timer = window.setInterval(() => { this.tick++ }, 1000)
  },
  beforeUnmount() {
    if (this.timer) window.clearInterval(this.timer)
  }
})
</script>

<style scoped>
.sec { font-size: 15px; color: var(--muted); margin: 20px 0 12px; }
.hint { color: var(--muted); font-size: 13px; margin-left: 12px; }
.plan-box { border: 1px solid var(--line); border-radius: 6px; padding: 12px; background: #fff; margin-top: 8px; }
.plan-head { display: flex; align-items: center; gap: 12px; margin-bottom: 10px; font-weight: 600; }
.pill { display: inline-block; padding: 2px 8px; border-radius: 10px; font-size: 12px; font-weight: 700; }
.pill.created { background: #ebf8ff; color: #2b6cb0; }
.pill.committed { background: #fffaf0; color: #c05621; }
.pill.released { background: #f0fff4; color: #2f855a; }
.pill.expired { background: #fff5f5; color: #c53030; }
.pill.shipped { background: #edf2f7; color: #4a5568; }
.reason { color: var(--muted); font-size: 12px; margin-left: 4px; }
.muted { color: var(--muted); }
.urgent { color: #c53030; font-weight: 700; }
</style>
