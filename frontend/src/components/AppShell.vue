<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute } from 'vue-router'
import {
  Bell,
  Box,
  Calendar,
  Close,
  Grid,
  Location,
  Menu,
  Refresh,
  Setting,
  UserFilled,
} from '@element-plus/icons-vue'

const route = useRoute()
const sidebarOpen = ref(false)

const navItems = [
  { label: '计划管理', to: '/plans', icon: Calendar },
  { label: '入库作业', to: '/plans', icon: Box },
  { label: '库存与货位', to: '/plans', icon: Location, disabled: true },
]

const pageTitle = computed(() => {
  if (route.name === 'allocation') return '库位分配'
  if (route.name === 'inbound') return '入库作业'
  return '计划管理'
})

function closeSidebar() {
  sidebarOpen.value = false
}

function refreshPage() {
  window.location.reload()
}
</script>

<template>
  <div class="app-shell">
    <button v-if="sidebarOpen" class="mobile-scrim" aria-label="关闭导航" @click="closeSidebar" />

    <aside class="app-sidebar" :class="{ 'is-open': sidebarOpen }">
      <div class="brand-block">
        <div class="brand-mark">供</div>
        <div class="brand-title">供应链系统</div>
        <button class="sidebar-close" aria-label="关闭导航" @click="closeSidebar"><Close /></button>
      </div>

      <div class="sidebar-section-label">WMS 演示中心</div>
      <nav class="sidebar-nav" aria-label="主导航">
        <RouterLink
          v-for="item in navItems"
          :key="item.label"
          :to="item.to"
          class="sidebar-link"
          :class="{ active: route.name === 'plans' && item.label === '计划管理' || route.name === 'inbound' && item.label === '入库作业' || route.name === 'allocation' && item.label === '入库作业', 'sidebar-link--disabled': item.disabled }"
          :aria-disabled="item.disabled || undefined"
          @click="item.disabled ? $event.preventDefault() : closeSidebar()"
        >
          <el-icon><component :is="item.icon" /></el-icon>
          <span>{{ item.label }}</span>
        </RouterLink>
      </nav>

      <div class="sidebar-section-label sidebar-section-label--secondary">演示说明</div>
      <div class="sidebar-note">
        <span class="status-dot" />
        <span>无 ERP 对接 · 内存演示状态</span>
      </div>

      <div class="sidebar-footer">
        <div class="sidebar-config"><el-icon><Setting /></el-icon><span>演示配置</span></div>
      </div>
    </aside>

    <section class="app-main">
      <header class="topbar">
        <button class="menu-trigger" aria-label="打开导航" @click="sidebarOpen = true"><Menu /></button>
        <div class="topbar-left">
          <div class="app-launcher" aria-hidden="true"><Grid /></div>
          <div class="breadcrumb">
            <span class="breadcrumb-muted">WMS</span>
            <span class="breadcrumb-divider">/</span>
            <span>{{ pageTitle }}</span>
          </div>
        </div>
        <div class="topbar-actions">
          <span class="topbar-chip"><span class="status-dot" />演示环境</span>
          <button class="topbar-icon" type="button" aria-label="刷新页面" @click="refreshPage"><Refresh /></button>
          <button class="topbar-icon notification-button" type="button" aria-label="通知">
            <Bell />
            <span class="notification-badge">3</span>
          </button>
          <div class="topbar-user"><el-icon><UserFilled /></el-icon><span>操作员</span></div>
        </div>
      </header>

      <main class="page-container">
        <RouterView />
        <div class="app-footer">WMS 高架库位推荐 DEMO <span>·</span> 固定种子数据</div>
      </main>
    </section>
  </div>
</template>
