import { createRouter, createWebHistory } from 'vue-router'
import PlansView from './views/PlansView.vue'
import InboundJobView from './views/InboundJobView.vue'
import AllocationView from './views/AllocationView.vue'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', redirect: '/plans' },
    { path: '/plans', name: 'plans', component: PlansView },
    { path: '/inbound/:planId', name: 'inbound', component: InboundJobView },
    { path: '/allocation/:planId', name: 'allocation', component: AllocationView },
  ],
  scrollBehavior: () => ({ top: 0 }),
})

export default router

