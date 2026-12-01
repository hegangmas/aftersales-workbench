import { ref } from 'vue'
import { emptyFilters } from './useBoardQueues'
import {
  canSee,
  defaultViewForRole,
  guardViewForRole as guardRoleView
} from '../nav/menuConfig'
import { orderNumber } from '../status'

const VALID_VIEWS = [
  'dispatch',
  'pool',
  'mine',
  'device',
  'knowledge',
  'due',
  'security',
  'denied',
  'admin-customers',
  'admin-sop',
  'admin-reports',
  'admin-accounts'
]

export function useAppRoute({
  account,
  role,
  problem,
  boardItems,
  boardFilters,
  boardCursors,
  boardPage,
  dueScope,
  run,
  closeMenus,
  loadBoard,
  loadMine,
  loadDue,
  loadCustomersList,
  loadMonthlyReport,
  loadAccounts,
  refreshAssignees,
  showProblem,
  openProblem
}) {
  const view = ref('pool')
  const devicePrefill = ref('')

  function guardViewForRole(reqView) {
    return guardRoleView(role.value, reqView)
  }

  function applyDefaultView() {
    view.value = defaultViewForRole(account.value?.role)
  }

  function resetRoute() {
    view.value = 'pool'
  }

  function withDebug(params) {
    if (new URLSearchParams(location.search).get('debug') === '1') params.set('debug', '1')
    return params
  }

  function syncUrl(push = false) {
    if (!account.value) {
      const keepDebug = new URLSearchParams(location.search).get('debug') === '1'
      const target = keepDebug ? location.pathname + '?debug=1' : location.pathname
      if ((location.pathname + location.search) !== target) history.replaceState(null, '', target)
      return
    }
    const params = withDebug(new URLSearchParams())
    if (view.value === 'detail' && problem.value) {
      params.set('problem', orderNumber(problem.value))
    } else {
      params.set('view', view.value)
    }
    const target = '?' + params.toString()
    if (location.search === target) return
    if (push) history.pushState(null, '', target)
    else history.replaceState(null, '', target)
  }

  async function loadViewData(targetView) {
    if (targetView === 'mine') await loadMine(false)
    else if (targetView === 'dispatch' || targetView === 'pool') await loadBoard()
    else if (targetView === 'admin-customers') await loadCustomersList()
    else if (targetView === 'admin-reports') await loadMonthlyReport()
    else if (targetView === 'admin-accounts') {
      await loadAccounts()
      await refreshAssignees()
    }
  }

  async function restoreRoute() {
    const params = new URLSearchParams(location.search)
    const problemId = params.get('problem')
    if (problemId) {
      await showProblem(problemId, { fromPopState: true })
      return
    }
    let reqView = params.get('view')
    if (reqView === 'tickets') {
      const legacyTab = params.get('tab')
      reqView = ['dispatch', 'pool', 'mine'].includes(legacyTab) ? legacyTab : defaultViewForRole(role.value)
    }
    if (reqView && VALID_VIEWS.includes(reqView)) {
      view.value = guardViewForRole(reqView)
    } else {
      view.value = defaultViewForRole(role.value)
    }
    await loadViewData(view.value)
    syncUrl(false)
  }

  function handlePopState() {
    if (account.value) run(restoreRoute)
  }

  function openWorkbenchTab() {
    closeMenus()
    if (problem.value) {
      view.value = 'detail'
      syncUrl(true)
      return
    }
    if (boardItems.value.length && canSee(role.value, 'pool')) {
      openProblem(boardItems.value[0].id)
      return
    }
    view.value = 'detail'
    syncUrl(true)
  }

  function openPoolWithBucket(bucket) {
    if (!canSee(role.value, 'pool')) {
      view.value = 'denied'
      syncUrl(true)
      return
    }
    view.value = 'pool'
    boardFilters.value = { ...emptyFilters(), bucket: bucket || '' }
    boardCursors.value = [null]
    boardPage.value = 0
    syncUrl(true)
    return run(loadBoard)
  }

  function showNav(next) {
    closeMenus()
    const resolved = guardViewForRole(next)
    view.value = resolved
    syncUrl(true)
    return run(() => loadViewData(resolved))
  }

  function showAdmin(next) {
    closeMenus()
    const resolved = guardViewForRole(next)
    view.value = resolved
    syncUrl(true)
    return run(() => loadViewData(resolved))
  }

  function jumpToDevice(sn) {
    devicePrefill.value = sn || ''
    showNav('device')
  }

  function openDue(scope) {
    closeMenus()
    if (!canSee(role.value, 'due')) {
      view.value = 'denied'
      syncUrl(true)
      return
    }
    dueScope.value = scope === 'mine' ? 'mine' : 'team'
    view.value = 'due'
    syncUrl(true)
    return run(() => loadDue(false))
  }

  function backToHomeList() {
    showNav(defaultViewForRole(role.value))
  }

  return {
    view,
    devicePrefill,
    guardViewForRole,
    applyDefaultView,
    resetRoute,
    syncUrl,
    restoreRoute,
    handlePopState,
    openWorkbenchTab,
    openPoolWithBucket,
    showNav,
    showAdmin,
    jumpToDevice,
    openDue,
    backToHomeList
  }
}
