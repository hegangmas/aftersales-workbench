<template>
  <div v-if="!authReady" class="booting"></div>
  <LoginScreen
    v-else-if="!account" ref="loginPanel"
    v-model:username="username" v-model:password="password" v-model:remember="rememberAccount"
    :busy="busy" :error="error" @submit="signIn"
  />
  <div v-else class="v12-shell" @click="closeMenus">
    <TopNav
      ref="topNav"
      v-model:agent-status="agentStatus"
      :account="account" :due-count="dueCount" :view-role="viewRole"
      :view-options="viewRoleChoices(role)"
      @update:view-role="changeViewRole"
      @toggle-sidebar="sidebarCollapsed = !sidebarCollapsed"
      @navigate="showNav" @open-due="openDue"
      @save-duty="saveDutyStatus" @sign-out="signOut"
    />
    <CallBridgeShell v-if="role !== 'provider' && role !== 'oem'" :role="role" @open-problem="openProblem" />

    <div class="v12-layout">
      <SideNav
        :role="viewRole || role" :view="view" :collapsed="sidebarCollapsed"
        @select="showNav" @open-workbench="openWorkbenchTab"
        @open-admin="showAdmin" @toggle-collapse="sidebarCollapsed = !sidebarCollapsed"
      />

      <main class="v12-main">
        <SampleDataBanner v-if="['admin', 'dispatcher', 'quality'].includes(role)" :role="role" @cleared="reloadAfterSampleClear" />
        <div v-if="error" ref="errorSummary" tabindex="-1" class="error-banner">
          <el-alert :title="error" type="error" :closable="false" show-icon />
          <button v-if="conflict" class="btn secondary" type="button" @click="refreshAfterConflict">一键刷新工单</button>
          <button v-else-if="problem && view === 'detail'" class="btn secondary" type="button" @click="openProblem(problem.id)">刷新问题单</button>
        </div>

        <!-- 受理工作台 -->
        <template v-if="view === 'detail'">
          <PersonalWorkbench
            v-if="problem"
            :problem="problem" :draft="draft" :account="account" :busy="busy"
            :can-process="canProcess" :can-handoff="canHandoff" :handling-denied="handlingDenied"
            :next-action="nextAction" :refresh-note="refreshNote" :assignees="assignees"
            :evidence-labels="evidenceLabels" :field-in-progress="fieldInProgress"
            @back="backToHomeList" @open="openProblem" @claim="claim"
            @save-note="saveNote" @save-schedule="saveSchedule" @begin-callback="beginCallback"
            @save-outcome="saveOutcome" @handoff="handoff" @withdraw="withdrawDispatch"
            @link="saveFieldLink" @field-result="saveFieldResult" @suspend="suspendTicket"
            @quick-close="quickCloseTicket" @escalate="escalateTicket" @add-evidence="saveEvidence"
            @assess="saveAssessment" @update-fields="updateFields"
            @go-device="jumpToDevice" @go-knowledge="showNav('knowledge')"
            @bind-device="bindDevice" @assign-v11="assignV11" @dispatch-v11="dispatchV11" @dispatch-panel="submitDispatchPanel"
            @lz-callback="lzCallbackV11" @accept-v11="acceptV11" @reopen-v11="reopenV11"
            @cancel-v11="cancelV11"
          />
          <WorkbenchLanding
            v-else
            :recent="boardItems"
            :can-search-device="canSee(viewRole || role, 'device')"
            @open="openProblem"
            @search-device="jumpToDevice"
          />
        </template>

        <!-- 调度大屏 -->
        <CallCenterView v-else-if="view === 'calls' && canSee(viewRole || role, 'calls')" @open="openProblem" />

        <DispatchDashboard
          v-else-if="view === 'dispatch' && canSee(viewRole || role, 'dispatch')"
          :items="boardItems" :summary="summary" :assignees="assignees" :busy="busy"
          @open="openProblem" @open-board="openPoolWithBucket"
          @claim="claimFromDispatch" @force-distribute="runForceDistribute"
        />

        <!-- 统一工单池 / 坐席全量只读查询 -->
        <ProblemBoard
          v-else-if="view === 'pool' && canSee(viewRole || role, 'pool')"
          :items="boardItems" :total="boardTotal" :page="boardPage" :page-size="pageSize"
          :has-next="boardHasNext" :busy="busy" :readonly="poolReadonly" :filters="boardFilters"
          :summary="summary" :categories="boardCategories" :assignees="assignees"
          @open="openProblem" @claim="claimRow" @search="searchBoard" @page="goToBoardPage"
        />

        <!-- 我的待办（工程师采用 A3 专属首屏） -->
        <EngineerHome
          v-else-if="view === 'mine' && (viewRole || role) === 'engineer'"
          :items="mineItems" :busy="busy"
          @open="openProblem" @accept="claimRow"
        />
        <QueueList
          v-else-if="view === 'mine'"
          :items="mineItems" :total="mineTotal" :busy="busy" :has-more="Boolean(mineNext)"
          empty="当前没有负责中的工单" @open="openProblem" @more="moreMine"
        />

        <!-- 到期回访提醒 -->
        <template v-else-if="view === 'due' && canSee(role, 'due')">
          <header class="page-head">
            <div>
              <h1>到期回访提醒</h1>
              <p>{{ dueScope === 'mine' ? '我负责且已到回访时间的工单' : '团队已到回访时间的工单' }}</p>
            </div>
            <div class="scope-switch" role="group">
              <button type="button" :aria-pressed="dueScope === 'mine'" @click="openDue('mine')">我的</button>
              <button type="button" :aria-pressed="dueScope === 'team'" @click="openDue('team')">团队</button>
            </div>
          </header>
          <QueueList
            :items="dueItems" :total="dueTotal" :busy="busy" :has-more="Boolean(dueNext)"
            empty="当前没有到期回访工单" @open="openProblem" @more="moreDue"
          />
        </template>

        <!-- 设备档案与建单 -->
        <DeviceLookupView
          v-else-if="view === 'device' && canSee(role, 'device')"
          :busy="busy" :initial-query="devicePrefill" :account="account"
          @open="openProblem" @created="onTicketCreated"
        />

        <!-- 知识库 SOP（严格只读） -->
        <KnowledgeSopView v-else-if="view === 'knowledge'" />

        <!-- 管理区 -->
        <AdminCustomersView
          v-else-if="view === 'admin-customers' && canSee(role, 'admin-customers')"
          :customers="customers" @refresh="loadCustomersList"
        />
        <AdminSopView v-else-if="view === 'admin-sop' && canSee(role, 'admin-sop')" />
        <AdminReportsView
          v-else-if="view === 'admin-reports' && canSee(role, 'admin-reports')"
          :monthly-report="monthlyReport" @refresh="loadMonthlyReport"
        />
        <AccountPanel
          v-else-if="view === 'admin-accounts' && canSee(role, 'admin-accounts')"
          :accounts="accounts" :busy="busy" :notice="accountNotice"
          :create-account="addAccount" :reset-password="resetAccountPassword"
          @toggle="toggleAccount"
        />

        <!-- 安全与改密 -->
        <PasswordPanel
          v-else-if="view === 'security'" :busy="busy" :notice="passwordNotice"
          :change-password="changeOwnPassword"
        />

        <!-- A1：越权访问 URL 提示无权限 -->
        <section v-else class="panel denied-panel">
          <h2>无权限访问</h2>
          <p class="muted">当前账号角色暂无权访问该页面，请通过左侧菜单进入授权功能。</p>
          <button type="button" class="btn primary" @click="backToHomeList">返回首页</button>
        </section>
      </main>
    </div>

    <footer class="v11-footer">
      <span>售后中台 · 让充电服务更简单</span>
    </footer>
  </div>
</template>

<script setup>
import { computed, defineAsyncComponent, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import CallBridgeShell from './components/callbridge/CallBridgeShell.vue'
import SampleDataBanner from './components/SampleDataBanner.vue'
import LoginScreen from './components/LoginScreen.vue'
import QueueList from './components/QueueList.vue'
import WorkbenchLanding from './components/workbench/WorkbenchLanding.vue'
import CallCenterView from './views/CallCenterView.vue'
import SideNav from './components/layout/SideNav.vue'
import TopNav from './components/layout/TopNav.vue'
import { useAppRoute } from './composables/useAppRoute'
import { emptyFilters, useBoardQueues } from './composables/useBoardQueues'
import { useProblemActions } from './composables/useProblemActions'
import { useProblemDraft } from './composables/useProblemDraft'
import { canSee, defaultViewForRole } from './nav/menuConfig'
import { setActiveViewRole, viewRoleChoices } from './nav/viewRole'
import {
  assignableAccounts, changePassword, createAccount, currentAccount,
  fetchMonthlyReport, listAccounts, listCustomers, loadProblem, login, logout,
  resetAccountPassword as resetAccountPasswordApi, setAccountEnabled, updateOwnDuty
} from './api/workbench'

const AccountPanel = defineAsyncComponent(() => import(/* webpackChunkName: "view-account" */ './views/AccountPanel.vue'))
const AdminCustomersView = defineAsyncComponent(() => import(/* webpackChunkName: "view-admin-customers" */ './views/AdminCustomersView.vue'))
const AdminReportsView = defineAsyncComponent(() => import(/* webpackChunkName: "view-admin-reports" */ './views/AdminReportsView.vue'))
const AdminSopView = defineAsyncComponent(() => import(/* webpackChunkName: "view-admin-sop" */ './views/admin/AdminSopView.vue'))
const DeviceLookupView = defineAsyncComponent(() => import(/* webpackChunkName: "view-device" */ './views/DeviceLookupView.vue'))
const DispatchDashboard = defineAsyncComponent(() => import(/* webpackChunkName: "view-dispatch" */ './views/DispatchDashboard.vue'))
const EngineerHome = defineAsyncComponent(() => import(/* webpackChunkName: "view-engineer" */ './views/EngineerHome.vue'))
const KnowledgeSopView = defineAsyncComponent(() => import(/* webpackChunkName: "view-knowledge-sop" */ './views/knowledge/KnowledgeSopView.vue'))
const PasswordPanel = defineAsyncComponent(() => import(/* webpackChunkName: "view-password" */ './views/PasswordPanel.vue'))
const PersonalWorkbench = defineAsyncComponent(() => import(/* webpackChunkName: "view-workbench" */ './views/PersonalWorkbench.vue'))
const ProblemBoard = defineAsyncComponent(() => import(/* webpackChunkName: "view-board" */ './views/ProblemBoard.vue'))

const REMEMBER_KEY = 'songguo-workbench-username'
const pageSize = 20

const account = ref(null)
const authReady = ref(false)
const username = ref('')
const password = ref('')
const rememberAccount = ref(false)
const agentStatus = ref('ready')
const sidebarCollapsed = ref(false)

const problem = ref(null)
const busy = ref(false)
const error = ref('')
const errorSummary = ref(null)
const loginPanel = ref(null)
const topNav = ref(null)
const conflict = ref(false)
const accounts = ref([])
const assignees = ref([])
const customers = ref([])
const monthlyReport = ref(null)
const accountNotice = ref('')
const passwordNotice = ref('')
const evidenceLabels = { customer: '车主确认', platform: '平台充电记录', field: '现场复测' }

const {
  boardItems, boardTotal, boardPage, boardHasNext, boardCategories, boardFilters, boardCursors, summary,
  dueScope, dueItems, dueTotal, dueNext, mineItems, mineTotal, mineNext,
  loadBoard, loadDue, loadMine, refreshQueues: refreshBoardQueues, resetQueues
} = useBoardQueues(pageSize)

function ownerLabel(value) { return !value || value === 'early' ? '无主' : value }
function unowned(item) { return !item?.owner || item.owner === 'early' }
function canHandle(current) {
  if (!current || ['resolved', 'closed', 'cancelled'].includes(current.state)) return false
  if (['admin', 'dispatcher', 'quality'].includes(account.value?.role)) return true
  if (unowned(current)) return false
  return account.value?.username === current.owner
}

const {
  draft, refreshNote, beginCallback, snapshotDraft, fillFromServer, restoreDraft, resetDraft
} = useProblemDraft({ canHandle, unowned, account, assignees })

const role = computed(() => account.value?.role)
const viewRole = ref('')
watch(role, next => {
  viewRole.value = next || ''
  setActiveViewRole('')
}, { immediate: true })
const poolReadonly = computed(() => !['admin', 'dispatcher', 'quality'].includes(role.value))
const dueCount = computed(() => (summary.value ? Number(summary.value.due || 0) : 0))
const fieldInProgress = computed(() => problem.value?.fieldOrders?.some(item => ['linked', 'in_progress', 'dispatched', 'accepted', 'arrived'].includes(item.state)))
const nextAction = computed(() => {
  const cur = problem.value
  if (!cur) return ''
  if (['closed', 'resolved', 'cancelled'].includes(cur.state)) return '终态，不再写入'
  if (cur.devicePending) return '请先补齐设备 SN'
  if (cur.state === 'pending_accept') return '请核对完工回传与旧件并验收闭环'
  if (cur.state === 'pending_callback') return '等待智享乐装回传'
  return '处理排查、记录证据或派单'
})
const canProcess = computed(() => canHandle(problem.value))
const handlingDenied = computed(() => {
  const cur = problem.value
  if (!cur || ['resolved', 'closed', 'cancelled'].includes(cur.state) || canHandle(cur)) return ''
  if (unowned(cur)) return '该工单处于待分配状态，请先点击「承接处理」后再操作。'
  return '当前工单由 ' + ownerLabel(cur.owner) + ' 负责，当前账号无权直接写入。'
})
const canHandoff = computed(() => Boolean(problem.value) && !['resolved', 'closed', 'cancelled'].includes(problem.value.state))

function closeMenus() { topNav.value?.closeMenus() }
async function loadAccounts() {
  if (account.value?.role !== 'admin') { accounts.value = []; return }
  accounts.value = await listAccounts()
}
async function loadCustomersList() { customers.value = await listCustomers() }
async function loadMonthlyReport() { monthlyReport.value = await fetchMonthlyReport() }
async function refreshAssignees() { assignees.value = await assignableAccounts() }

const {
  view, devicePrefill,
  applyDefaultView, resetRoute, syncUrl, restoreRoute, handlePopState,
  openWorkbenchTab, openPoolWithBucket,
  showNav, showAdmin, jumpToDevice, openDue, backToHomeList
} = useAppRoute({
  account, role, navRole: viewRole, problem, boardItems, boardFilters, boardCursors, boardPage, dueScope,
  run, closeMenus, loadBoard, loadMine, loadDue,
  loadCustomersList, loadMonthlyReport, loadAccounts, refreshAssignees,
  showProblem: (id, options) => showProblem(id, options),
  openProblem: id => openProblem(id)
})

function changeViewRole(next) {
  viewRole.value = next
  setActiveViewRole(next && next !== role.value ? next : '')
  showNav(defaultViewForRole(next))
}

function refreshQueues() { return refreshBoardQueues(view.value === 'mine' ? 'mine' : 'board') }

async function showProblem(id, options) {
  const preserve = Boolean(options && options.preserveDraft)
  const fromPopState = Boolean(options && options.fromPopState)
  const saved = preserve ? snapshotDraft() : null
  const [loaded, assignable] = await Promise.all([loadProblem(id), assignableAccounts()])
  problem.value = loaded
  assignees.value = assignable
  view.value = 'detail'
  if (preserve) restoreDraft(saved, problem.value)
  else fillFromServer(problem.value)
  syncUrl(!fromPopState)
}

function openProblem(id) {
  closeMenus()
  return run(() => showProblem(id))
}

const {
  claim, bindDevice, assignV11, dispatchV11, submitDispatchPanel, lzCallbackV11, acceptV11, cancelV11, reopenV11, updateFields,
  saveNote, handoff, saveSchedule, saveOutcome, withdrawDispatch, saveFieldLink,
  saveFieldResult, suspendTicket, quickCloseTicket, escalateTicket, saveEvidence,
  saveAssessment, claimRow, claimFromDispatch, runForceDistribute
} = useProblemActions({ problem, draft, boardItems, run, showProblem, refreshQueues })

function clearAccount() {
  account.value = null
  problem.value = null
  resetQueues()
  resetDraft()
  passwordNotice.value = ''
  accountNotice.value = ''
  conflict.value = false
  resetRoute()
  closeMenus()
}

function reloadAfterSampleClear() { return canSee(role.value, 'pool') ? loadBoard() : loadMine(false) }

async function prepareWorkspace() {
  agentStatus.value = account.value?.dutyStatus || 'ready'
  applyDefaultView()
  await Promise.all([loadAccounts(), refreshAssignees()])
  boardFilters.value = emptyFilters()
  boardCursors.value = [null]
  boardPage.value = 0
  if (canSee(role.value, 'pool')) await loadBoard()
  else await loadMine(false)
  await restoreRoute()
}

function signIn() {
  return run(async () => {
    try {
      const name = username.value.trim()
      username.value = name
      account.value = await login(name, password.value)
      if (rememberAccount.value) localStorage.setItem(REMEMBER_KEY, name)
      else localStorage.removeItem(REMEMBER_KEY)
      await prepareWorkspace()
    } finally {
      password.value = ''
    }
  })
}

function signOut() {
  return run(async () => {
    await logout()
    clearAccount()
    syncUrl()
  })
}

function saveDutyStatus() {
  return run(async () => {
    await updateOwnDuty(agentStatus.value)
    await refreshAssignees()
  })
}

function onTicketCreated(id) {
  openProblem(id)
  refreshQueues()
}

function refreshAfterConflict() {
  return run(async () => {
    conflict.value = false
    await showProblem(problem.value.id, { preserveDraft: true })
  })
}

function searchBoard(filters) {
  boardFilters.value = filters
  boardCursors.value = [null]
  boardPage.value = 0
  return run(loadBoard)
}

function goToBoardPage(target) {
  return run(async () => {
    const last = Math.max(0, Math.ceil(boardTotal.value / pageSize) - 1)
    const page = Math.max(0, Math.min(target, last))
    if (page === boardPage.value) return
    if (page < boardPage.value) {
      boardPage.value = page
      await loadBoard()
      return
    }
    while (boardPage.value < page && boardHasNext.value) {
      boardPage.value += 1
      await loadBoard()
    }
  })
}

function moreDue() { return run(() => loadDue(true)) }
function moreMine() { return run(() => loadMine(true)) }

function addAccount(form) {
  accountNotice.value = ''
  return run(async () => {
    await createAccount(form)
    await loadAccounts()
    await refreshAssignees()
    accountNotice.value = '账号已创建，列表已刷新'
  })
}
function toggleAccount(item) {
  return run(async () => {
    await setAccountEnabled(item.username, !item.enabled)
    await loadAccounts()
    await refreshAssignees()
  })
}
function changeOwnPassword(form) {
  return run(async () => {
    await changePassword(form)
    passwordNotice.value = '密码已更新，当前会话保持登录。'
  })
}
function resetAccountPassword(form) {
  return run(async () => {
    await resetAccountPasswordApi(form.username, form.password)
    accountNotice.value = '已重置该账号密码。'
    await loadAccounts()
  })
}

async function run(action, options) {
  if (busy.value) return false
  busy.value = true
  error.value = ''
  conflict.value = false
  try {
    await action()
    return true
  } catch (failure) {
    error.value = failure.message
    conflict.value = Boolean(options && options.conflict && failure.status === 409 && problem.value)
    await nextTick()
    if (loginPanel.value && loginPanel.value.focusError) loginPanel.value.focusError()
    else if (errorSummary.value) errorSummary.value.focus()
    return false
  } finally {
    busy.value = false
  }
}

// B6：详情页每 10 秒静默轮询，仅 updatedAt 或 version 变化时更新
let detailPollTimer = null
function stopDetailPoll() {
  if (detailPollTimer) {
    window.clearInterval(detailPollTimer)
    detailPollTimer = null
  }
}

watch([view, () => problem.value?.id], ([curView, curId]) => {
  stopDetailPoll()
  if (curView === 'detail' && curId && account.value) {
    detailPollTimer = window.setInterval(async () => {
      if (busy.value || !problem.value || view.value !== 'detail') return
      try {
        const latest = await loadProblem(problem.value.id)
        if (latest && (latest.updatedAt !== problem.value.updatedAt || latest.version !== problem.value.version)) {
          problem.value = latest
        }
      } catch (ignore) {
        // 后台轮询失败静默忽略，不打断用户当前操作
      }
    }, 10000)
  }
})

onMounted(async () => {
  if (window.innerWidth < 1260) sidebarCollapsed.value = true
  const saved = localStorage.getItem(REMEMBER_KEY)
  if (saved) {
    username.value = saved
    rememberAccount.value = true
  }
  window.addEventListener('workbench-session-expired', clearAccount)
  window.addEventListener('popstate', handlePopState)
  try {
    account.value = await currentAccount()
  } catch (ignore) {
    return
  } finally {
    authReady.value = true
  }
  if (account.value) await run(prepareWorkspace)
})

onUnmounted(() => {
  stopDetailPoll()
  window.removeEventListener('workbench-session-expired', clearAccount)
  window.removeEventListener('popstate', handlePopState)
})
</script>
