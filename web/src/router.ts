import { createRouter, createWebHistory } from 'vue-router'

import MasterDataView from './modules/erp/MasterDataView.vue'
import BatchView from './modules/erp/BatchView.vue'
import OpeningView from './modules/erp/OpeningView.vue'
import InventoryView from './modules/erp/InventoryView.vue'
import StocktakeView from './modules/erp/StocktakeView.vue'
import SupplierView from './modules/erp/SupplierView.vue'
import RequisitionView from './modules/erp/RequisitionView.vue'
import PurchaseOrderView from './modules/erp/PurchaseOrderView.vue'
import ReceiptView from './modules/erp/ReceiptView.vue'
import ReservationView from './modules/erp/ReservationView.vue'
import OmsPlaceholder from './modules/oms/OmsPlaceholder.vue'
import BridgePlaceholder from './modules/bridge/BridgePlaceholder.vue'

export const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', redirect: '/erp/inventory' },
    { path: '/erp/masterdata', component: MasterDataView, meta: { title: 'SKU 与仓库' } },
    { path: '/erp/batches', component: BatchView, meta: { title: '批次' } },
    { path: '/erp/opening', component: OpeningView, meta: { title: '期初建账' } },
    { path: '/erp/inventory', component: InventoryView, meta: { title: '库存台账' } },
    { path: '/erp/stocktake', component: StocktakeView, meta: { title: '盘点' } },
    { path: '/erp/suppliers', component: SupplierView, meta: { title: '供应商' } },
    { path: '/erp/requisitions', component: RequisitionView, meta: { title: '采购申请' } },
    { path: '/erp/purchase-orders', component: PurchaseOrderView, meta: { title: '采购订单' } },
    { path: '/erp/receipts', component: ReceiptView, meta: { title: '收货质检' } },
    { path: '/erp/reservations', component: ReservationView, meta: { title: '预占' } },
    { path: '/oms', component: OmsPlaceholder, meta: { title: 'OMS' } },
    { path: '/bridge', component: BridgePlaceholder, meta: { title: '交接区' } }
  ]
})
