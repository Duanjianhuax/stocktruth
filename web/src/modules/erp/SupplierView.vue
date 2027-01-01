<template>
  <div>
    <div class="page-head">
      <h2>供应商</h2>
      <ZoneBadge zone="erp" domain="采购域" note="采购订单的供货方主数据" />
    </div>

    <div class="table-wrap">
      <div class="corner-tag">只读 · 来自 ERP</div>
      <el-table :data="list" border size="small" empty-text="暂无供应商">
        <el-table-column prop="code" label="编码" width="140" />
        <el-table-column prop="name" label="名称" />
        <el-table-column prop="contact" label="联系人" width="140" />
        <el-table-column prop="enabled" label="启用" width="80" />
      </el-table>
    </div>

    <h3 class="form-title">新建供应商</h3>
    <el-form inline>
      <el-form-item label="编码"><el-input v-model="form.code" style="width:150px" /></el-form-item>
      <el-form-item label="名称"><el-input v-model="form.name" style="width:220px" /></el-form-item>
      <el-form-item label="联系人"><el-input v-model="form.contact" style="width:150px" /></el-form-item>
      <el-form-item><span :title="isReadonly ? '演示环境只读' : ''"><el-button type="primary" :disabled="isReadonly" @click="add">提交</el-button></span></el-form-item>
    </el-form>
  </div>
</template>

<script lang="ts">
import http, { isReadonly, notifyError } from '../../shared/http'
import ZoneBadge from '../../shared/ZoneBadge.vue'
import { ElMessage } from 'element-plus'

export default {
  components: { ZoneBadge },
  data() {
    return { list: [] as any[], form: { code: '', name: '', contact: '' } }
  },
  computed: {
    isReadonly(): boolean { return isReadonly.value }
  },
  methods: {
    async load() { this.list = await http.get('/erp/suppliers') },
    async add() {
      try {
        await http.post('/erp/suppliers', this.form)
        ElMessage.success('供应商已创建')
        this.form = { code: '', name: '', contact: '' }
        this.load()
      } catch (e: any) { notifyError(e) }
    }
  },
  mounted() { this.load() }
}
</script>

<style scoped>
.form-title { font-size: 15px; color: var(--muted); margin: 20px 0 12px; }
</style>
