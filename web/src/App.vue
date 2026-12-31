<template>
  <el-container class="shell">
    <el-aside width="230px" class="aside">
      <div class="brand">
        <span class="logo">ST</span>
        <div><div class="name">账实</div><div class="sub">stocktruth</div></div>
      </div>

      <div class="group-head erp">ERP</div>
      <router-link v-for="m in erpMenus" :key="m.path" :to="m.path" class="nav-link"
        :class="{ active: $route.path === m.path }">{{ m.label }}</router-link>

      <div class="group-head erp">采购</div>
      <router-link v-for="m in purchaseMenus" :key="m.path" :to="m.path" class="nav-link"
        :class="{ active: $route.path === m.path }">{{ m.label }}</router-link>

      <div class="group-head oms">OMS・P4 开放</div>
      <router-link to="/oms" class="nav-link disabled" :class="{ active: $route.path === '/oms' }">订单中心（占位）</router-link>

      <div class="group-head bridge">交接区・P3 开放</div>
      <router-link to="/bridge" class="nav-link disabled" :class="{ active: $route.path === '/bridge' }">对账（占位）</router-link>
    </el-aside>

    <el-container>
      <el-header class="header">
        <span class="crumb">{{ $route.meta.title }}</span>
      </el-header>
      <el-main class="main"><router-view /></el-main>
    </el-container>
  </el-container>
</template>

<script lang="ts" setup>
const erpMenus = [
  { path: '/erp/masterdata', label: 'SKU 与仓库' },
  { path: '/erp/batches', label: '批次' },
  { path: '/erp/opening', label: '期初建账' },
  { path: '/erp/inventory', label: '库存台账' },
  { path: '/erp/stocktake', label: '盘点' }
]

const purchaseMenus = [
  { path: '/erp/suppliers', label: '供应商' },
  { path: '/erp/requisitions', label: '采购申请' },
  { path: '/erp/purchase-orders', label: '采购订单' },
  { path: '/erp/receipts', label: '收货质检' },
  { path: '/erp/reservations', label: '预占' }
]
</script>

<style scoped>
.shell { height: 100vh; }
.aside { background: #1a202c; color: #cbd5e0; padding: 16px 0; }
.brand { display: flex; align-items: center; gap: 10px; padding: 0 20px 18px; }
.logo { width: 34px; height: 34px; border-radius: 8px; background: var(--erp); color: #fff;
  display: grid; place-items: center; font-weight: 800; }
.name { font-weight: 700; color: #fff; }
.sub { font-size: 11px; letter-spacing: 2px; color: #a0aec0; }
.group-head { font-size: 12px; letter-spacing: 1px; padding: 14px 20px 6px; font-weight: 700; }
.group-head.erp { color: var(--erp); }
.group-head.oms { color: var(--oms); }
.group-head.bridge { color: var(--bridge); }
.nav-link { display: block; padding: 8px 20px; color: #cbd5e0; text-decoration: none; font-size: 14px; }
.nav-link:hover { background: #2d3748; color: #fff; }
.nav-link.active { background: #2d3748; border-left: 3px solid var(--erp); color: #fff; }
.nav-link.disabled.active { border-left-color: var(--oms); }
.header { background: #fff; border-bottom: 1px solid var(--line); display: flex; align-items: center; }
.crumb { color: var(--muted); font-size: 14px; }
.main { background: var(--bg); }
</style>
