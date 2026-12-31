<template>
  <div>
    <div class="page-head">
      <h2>SKU 与仓库</h2>
      <ZoneBadge zone="erp" domain="主数据域" note="这里的编码，是后面所有单据的锚" />
    </div>

    <el-row :gutter="20">
      <el-col :span="12">
        <div class="table-wrap">
          <div class="corner-tag">只读 · 来自 ERP</div>
          <el-table :data="skus" border size="small" empty-text="暂无 SKU">
            <el-table-column prop="code" label="编码" width="120" />
            <el-table-column prop="name" label="名称" />
            <el-table-column prop="spec" label="规格" width="90" />
            <el-table-column prop="unit" label="单位" width="60" />
            <el-table-column prop="shelfLifeDays" label="保质期(天)" width="100" align="right" />
          </el-table>
        </div>
      </el-col>
      <el-col :span="12">
        <div class="table-wrap">
          <div class="corner-tag">只读 · 来自 ERP</div>
          <el-table :data="warehouses" border size="small" empty-text="暂无仓库">
            <el-table-column prop="code" label="编码" width="120" />
            <el-table-column prop="name" label="名称" />
            <el-table-column prop="enabled" label="启用" width="80" />
          </el-table>
        </div>
      </el-col>
    </el-row>

    <el-row :gutter="40" style="margin-top:20px">
      <el-col :span="12">
        <h3 class="form-title">新建 SKU</h3>
        <el-form label-width="100px">
          <el-form-item label="编码"><el-input v-model="sku.code" /></el-form-item>
          <el-form-item label="名称"><el-input v-model="sku.name" /></el-form-item>
          <el-form-item label="规格"><el-input v-model="sku.spec" /></el-form-item>
          <el-form-item label="单位"><el-input v-model="sku.unit" placeholder="默认箱" /></el-form-item>
          <el-form-item label="保质期天数"><el-input-number v-model="sku.shelfLifeDays" :min="1" /></el-form-item>
          <el-form-item><el-button type="primary" @click="addSku">提交</el-button></el-form-item>
        </el-form>
      </el-col>
      <el-col :span="12">
        <h3 class="form-title">新建仓库</h3>
        <el-form label-width="100px">
          <el-form-item label="编码"><el-input v-model="wh.code" /></el-form-item>
          <el-form-item label="名称"><el-input v-model="wh.name" /></el-form-item>
          <el-form-item><el-button type="primary" @click="addWh">提交</el-button></el-form-item>
        </el-form>
      </el-col>
    </el-row>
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
      skus: [] as any[], warehouses: [] as any[],
      sku: { code: '', name: '', spec: '', unit: '箱', shelfLifeDays: 365 },
      wh: { code: '', name: '' }
    }
  },
  methods: {
    async load() {
      this.skus = await http.get('/erp/skus')
      this.warehouses = await http.get('/erp/warehouses')
    },
    async addSku() {
      try {
        await http.post('/erp/skus', this.sku)
        ElMessage.success('SKU 已创建')
        this.sku = { code: '', name: '', spec: '', unit: '箱', shelfLifeDays: 365 }
        this.load()
      } catch (e: any) { ElMessage.error(e.message) }
    },
    async addWh() {
      try {
        await http.post('/erp/warehouses', this.wh)
        ElMessage.success('仓库已创建')
        this.wh = { code: '', name: '' }
        this.load()
      } catch (e: any) { ElMessage.error(e.message) }
    }
  },
  mounted() { this.load() }
}
</script>

<style scoped>
.form-title { font-size: 15px; color: var(--muted); margin: 0 0 12px; }
</style>
