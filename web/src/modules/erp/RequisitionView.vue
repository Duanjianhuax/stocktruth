<template>
  <div>
    <div class="page-head">
      <h2>采购申请</h2>
      <ZoneBadge zone="erp" domain="采购域" note="申请 → 提交 → 转采购订单，只能转一次" />
    </div>

    <div class="table-wrap">
      <div class="corner-tag">只读 · 来自 ERP</div>
      <el-table :data="list" border size="small" empty-text="暂无申请单" @row-click="loadDetail">
        <el-table-column prop="no" label="单号" width="170" />
        <el-table-column prop="status" label="状态" width="120" />
        <el-table-column prop="applicant" label="申请人" width="110" />
        <el-table-column prop="remark" label="备注" />
        <el-table-column prop="createdAt" label="创建时间" width="180" />
      </el-table>
    </div>

    <h3 class="form-title">新建申请</h3>
    <div class="table-wrap">
      <div class="corner-tag">填写 · 写入走表单</div>
      <el-table :data="lines" border size="small">
        <el-table-column label="SKU" width="200">
          <template #default="{ row }">
            <el-select v-model="row.skuId" placeholder="SKU" style="width:100%">
              <el-option v-for="s in skus" :key="s.id" :label="s.name" :value="s.id" />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="数量" width="140">
          <template #default="{ row }"><el-input-number v-model="row.qty" :min="1" size="small" style="width:100%" /></template>
        </el-table-column>
        <el-table-column width="70">
          <template #default="{ $index }"><el-button link type="danger" @click="lines.splice($index,1)">删除</el-button></template>
        </el-table-column>
      </el-table>
    </div>
    <div style="margin-top:12px">
      <el-button @click="addLine">+ 加一行</el-button>
      <el-input v-model="remark" placeholder="备注" style="width:220px; margin-left:12px" />
      <el-input v-model="idemKey" placeholder="X-Idem-Key" style="width:220px; margin-left:12px" />
      <el-button type="primary" style="margin-left:12px" @click="create">提交申请</el-button>
    </div>

    <template v-if="detail">
      <h3 class="form-title">申请单 {{ detail.requisition.no }} · {{ detail.requisition.status }}</h3>
      <el-table :data="detail.lines" border size="small">
        <el-table-column prop="skuId" label="SKU ID" width="90" />
        <el-table-column prop="qty" label="数量" width="120" align="right" />
      </el-table>
      <div style="margin-top:12px">
        <el-button :disabled="detail.requisition.status !== 'DRAFT'" @click="submit">提交（SUBMITTED）</el-button>
      </div>

      <template v-if="detail.requisition.status === 'SUBMITTED'">
        <h3 class="form-title">转采购订单</h3>
        <el-form inline>
          <el-form-item label="供应商">
            <el-select v-model="conv.supplierId" style="width:160px">
              <el-option v-for="s in suppliers" :key="s.id" :label="s.name" :value="s.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="仓库">
            <el-select v-model="conv.warehouseId" style="width:160px">
              <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="预计到货">
            <el-date-picker v-model="conv.expectedDate" value-format="YYYY-MM-DD" type="date" />
          </el-form-item>
        </el-form>
        <div class="hint">转单需为每行填写单价（同一 SKU 只能一行，数量取自申请）</div>
        <el-table :data="conv.lines" border size="small">
          <el-table-column prop="skuId" label="SKU ID" width="90" />
          <el-table-column prop="qty" label="数量" width="120" align="right" />
          <el-table-column label="单价" width="160">
            <template #default="{ row }"><el-input-number v-model="row.unitPrice" :min="0" :precision="2" size="small" style="width:100%" /></template>
          </el-table-column>
        </el-table>
        <div style="margin-top:12px">
          <el-button type="primary" @click="convert">转订单</el-button>
        </div>
      </template>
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
      list: [] as any[], skus: [] as any[], suppliers: [] as any[], warehouses: [] as any[],
      lines: [{ skuId: null, qty: 1 }] as any[], remark: '', idemKey: 'pr-' + Date.now(),
      detail: null as any,
      conv: { supplierId: null, warehouseId: null, expectedDate: '', lines: [] as any[] }
    }
  },
  methods: {
    addLine() { this.lines.push({ skuId: null, qty: 1 }) },
    async load() { this.list = await http.get('/erp/requisitions') },
    async create() {
      try {
        const d = await http.post('/erp/requisitions',
          { applicant: 'web', remark: this.remark, lines: this.lines },
          { headers: { 'X-Idem-Key': this.idemKey } })
        ElMessage.success('申请单已建：' + d.requisition.no)
        this.idemKey = 'pr-' + Date.now()
        this.load()
        this.applyDetail(d)
      } catch (e: any) { ElMessage.error(e.message) }
    },
    async loadDetail(row: any) { this.applyDetail(await http.get(`/erp/requisitions/${row.no}`)) },
    applyDetail(d: any) {
      this.detail = d
      this.conv.lines = d.lines.map((l: any) => ({ skuId: l.skuId, qty: l.qty, unitPrice: 0 }))
    },
    async submit() {
      try {
        const d = await http.post(`/erp/requisitions/${this.detail.requisition.no}/submit`)
        ElMessage.success('已提交')
        this.applyDetail(d); this.load()
      } catch (e: any) { ElMessage.error(e.message) }
    },
    async convert() {
      try {
        const d = await http.post(`/erp/requisitions/${this.detail.requisition.no}/convert`, this.conv)
        ElMessage.success('已转为采购订单：' + d.purchaseOrder.no)
        this.applyDetail(await http.get(`/erp/requisitions/${this.detail.requisition.no}`))
        this.load()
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
</style>
