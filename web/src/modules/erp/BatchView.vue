<template>
  <div>
    <div class="page-head">
      <h2>批次</h2>
      <ZoneBadge zone="erp" domain="效期域" note="效期从建档第一天就进模型" />
    </div>

    <el-form inline>
      <el-form-item label="SKU">
        <el-select v-model="skuId" placeholder="选 SKU" style="width:180px" @change="load">
          <el-option v-for="s in skus" :key="s.id" :label="s.name" :value="s.id" />
        </el-select>
      </el-form-item>
    </el-form>

    <div class="table-wrap">
      <div class="corner-tag">只读 · 来自 ERP</div>
      <el-table :data="batches" border size="small" empty-text="该 SKU 暂无批次">
        <el-table-column prop="id" label="ID" width="80" />
        <el-table-column prop="batchNo" label="批次号" width="140" />
        <el-table-column prop="productionDate" label="生产日期" width="140" />
        <el-table-column prop="expiryDate" label="效期" width="140" />
        <el-table-column label="剩余天数" width="120">
          <template #default="{ row }">
            <span :class="{ expired: daysLeft(row.expiryDate) < 0, soon: daysLeft(row.expiryDate) >= 0 && daysLeft(row.expiryDate) < 30 }">
              {{ daysLeft(row.expiryDate) >= 0 ? daysLeft(row.expiryDate) + ' 天' : '已过期' }}
            </span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <h3 class="form-title">新建批次</h3>
    <el-form inline>
      <el-form-item label="SKU">
        <el-select v-model="form.skuId" placeholder="选 SKU" style="width:160px">
          <el-option v-for="s in skus" :key="s.id" :label="s.name" :value="s.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="批次号"><el-input v-model="form.batchNo" style="width:120px" /></el-form-item>
      <el-form-item label="生产日期"><el-date-picker v-model="form.productionDate" value-format="YYYY-MM-DD" type="date" /></el-form-item>
      <el-form-item label="效期"><el-date-picker v-model="form.expiryDate" value-format="YYYY-MM-DD" type="date" /></el-form-item>
      <el-form-item><el-button type="primary" @click="add">提交</el-button></el-form-item>
    </el-form>
  </div>
</template>

<script lang="ts">
import http, { notifyError } from '../../shared/http'
import ZoneBadge from '../../shared/ZoneBadge.vue'
import { ElMessage } from 'element-plus'

export default {
  components: { ZoneBadge },
  data() {
    return {
      skus: [] as any[], batches: [] as any[], skuId: null as any,
      form: { skuId: null, batchNo: '', productionDate: '', expiryDate: '' }
    }
  },
  methods: {
    daysLeft(d: string) {
      const diff = new Date(d).getTime() - new Date().setHours(0, 0, 0, 0)
      return Math.ceil(diff / 86400000)
    },
    async load() { this.batches = await http.get('/erp/batches', { params: { skuId: this.skuId } }) },
    async add() {
      try {
        await http.post('/erp/batches', this.form)
        ElMessage.success('批次已创建')
        this.skuId = this.form.skuId
        this.form = { skuId: this.skuId, batchNo: '', productionDate: '', expiryDate: '' }
        this.load()
      } catch (e: any) { notifyError(e) }
    }
  },
  async mounted() {
    this.skus = await http.get('/erp/skus')
    if (this.skus.length) { this.skuId = this.skus[0].id; this.load() }
  }
}
</script>

<style scoped>
.form-title { font-size: 15px; color: var(--muted); margin: 20px 0 12px; }
.expired { color: #c53030; font-weight: 600; }
.soon { color: var(--oms); font-weight: 600; }
</style>
