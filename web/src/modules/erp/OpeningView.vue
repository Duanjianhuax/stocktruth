<template>
  <div>
    <div class="page-head">
      <h2>期初建账</h2>
      <ZoneBadge zone="erp" domain="开账域" note="一次开账，每行必留一条 OPENING 流水" />
    </div>

    <el-alert type="warning" :closable="false" show-icon
      title="过期批次不可建为 AVAILABLE，只能 PENDING_QC；目标台账行已存在则整单拒绝（409）。" />

    <div class="table-wrap" style="margin-top:16px">
      <div class="corner-tag">填写 · 写入走表单</div>
      <el-table :data="lines" border size="small">
        <el-table-column label="SKU" width="180">
          <template #default="{ row }">
            <el-select v-model="row.skuId" placeholder="SKU" @change="onSkuChange(row)" style="width:100%">
              <el-option v-for="s in skus" :key="s.id" :label="s.name" :value="s.id" />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="仓库" width="150">
          <template #default="{ row }">
            <el-select v-model="row.warehouseId" placeholder="仓库" style="width:100%">
              <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="批次" width="170">
          <template #default="{ row }">
            <el-select v-model="row.batchId" placeholder="批次" style="width:100%">
              <el-option v-for="b in batchesOf(row.skuId)" :key="b.id" :label="b.batchNo + ' / ' + b.expiryDate" :value="b.id" />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="140">
          <template #default="{ row }">
            <el-select v-model="row.status" style="width:100%">
              <el-option label="AVAILABLE" value="AVAILABLE" />
              <el-option label="PENDING_QC" value="PENDING_QC" />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="数量" width="120">
          <template #default="{ row }"><el-input-number v-model="row.qty" :min="0" size="small" style="width:100%" /></template>
        </el-table-column>
        <el-table-column label="单位成本" width="130">
          <template #default="{ row }"><el-input-number v-model="row.unitCost" :min="0" :precision="2" size="small" style="width:100%" /></template>
        </el-table-column>
        <el-table-column width="70">
          <template #default="{ $index }"><el-button link type="danger" @click="lines.splice($index, 1)">删除</el-button></template>
        </el-table-column>
      </el-table>
    </div>

    <div style="margin-top:16px">
      <el-button @click="addLine">+ 加一行</el-button>
      <el-input v-model="idemKey" placeholder="X-Idem-Key（幂等键）" style="width:320px; margin-left:12px" />
      <el-button style="margin-left:12px" @click="regenKey">生成键</el-button>
      <el-button type="primary" style="margin-left:12px" @click="submit">提交建账</el-button>
    </div>

    <el-result v-if="result" icon="success" :title="'建账成功：' + result.bizNo">
      <template #sub-title>
        生成流水 {{ result.lines.length }} 条，台账行 {{ result.lines.length }} 行
      </template>
    </el-result>
  </div>
</template>

<script lang="ts">
import http, { notifyError } from '../../shared/http'
import ZoneBadge from '../../shared/ZoneBadge.vue'
import { ElMessage } from 'element-plus'

function newLine() {
  return { skuId: null, warehouseId: null, batchId: null, status: 'AVAILABLE', qty: 0, unitCost: 0 }
}

export default {
  components: { ZoneBadge },
  data() {
    return {
      skus: [] as any[], warehouses: [] as any[], batches: [] as any[],
      lines: [newLine()] as any[], idemKey: 'op-' + Date.now(), result: null as any
    }
  },
  methods: {
    newLine,
    addLine() { this.lines.push(newLine()) },
    regenKey() { this.idemKey = 'op-' + Date.now() },
    batchesOf(skuId: number) { return this.batches.filter((b: any) => b.skuId === skuId) },
    onSkuChange(row: any) { row.batchId = null },
    async submit() {
      try {
        this.result = await http.post('/erp/inventory/opening', { lines: this.lines }, {
          headers: { 'X-Idem-Key': this.idemKey }
        })
        ElMessage.success('建账成功')
      } catch (e: any) { notifyError(e) }
    }
  },
  async mounted() {
    this.skus = await http.get('/erp/skus')
    this.warehouses = await http.get('/erp/warehouses')
    this.batches = await http.get('/erp/batches')
  }
}
</script>
