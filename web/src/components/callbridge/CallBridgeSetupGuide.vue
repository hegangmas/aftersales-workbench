<template>
  <dialog ref="dialog" @close="$emit('close')" class="cb-dialog cb-dialog--wide" aria-labelledby="cb-setup-heading">
    <header class="cb-dialog-head">
      <h2 id="cb-setup-heading">工作手机配置</h2>
      <button type="button" class="btn btn--soft btn-sm" @click="dialog.close()">关闭</button>
    </header>
    <div class="cb-dialog-body cb-setup">
      <p class="cb-setup-note"><strong>适用机型（调试试用版）</strong> 本轮支持指定红米工作机。请使用工作 SIM，并按公司要求告知通话录音。</p>
      <ol>
        <li>
          <h3>下载并安装 CallBridge</h3>
          <p v-if="apkAvailable"><a class="btn primary btn-sm" href="./api/callbridge/app.apk" download>下载红米版 APK</a></p>
          <p v-else>管理员尚未发布安装包。</p>
          <p>在红米浏览器登录售后工作台后下载安装，系统询问时允许此来源安装。若旧版提示签名不同，请先卸载旧包或联系管理员。</p>
        </li>
        <li>
          <h3>开启系统通话录音</h3>
          <p>打开系统「电话 → 设置 → 通话录音」，按工作需要开启自动录音，或在试拨时手动录音。菜单位置因 HyperOS 和拨号器版本而异。试拨挂断后，先确认系统能生成录音。</p>
        </li>
        <li>
          <h3>设置服务器、设备编号与接口密钥</h3>
          <p>在 CallBridge 打开右上角「设置 → 工作台配置」，依次核对以下三项：</p>
          <p v-if="address" class="cb-setup-address">
            服务器地址 <strong class="mono">{{ address }}</strong>
            <button type="button" class="btn btn--soft btn-sm" @click="copyText(address, '服务器地址')">复制</button>
          </p>
          <p v-else>服务器地址尚未配置，请联系管理员。</p>
          <p v-if="apiKey" class="cb-setup-address">
            接口密钥（X-API-Key） <strong class="mono">{{ apiKey }}</strong>
            <button type="button" class="btn btn--soft btn-sm" @click="copyText(apiKey, '接口密钥')">复制</button>
          </p>
          <p v-else-if="credentialsRequired">接入需要设备凭据（X-API-Key），请联系管理员获取。</p>
          <p v-else>当前环境未配置服务端密钥（仅限受控内网联调，公网接入请联系管理员配置）。</p>
          <p>
            设备编号：<strong>{{ deviceId || '首次安装将自动生成 phone_xxxxxx，请将编号发给管理员绑定' }}</strong>。
            双卡手机请确认默认外呼使用工作 SIM。
          </p>
          <p v-if="copyHint" role="status">{{ copyHint }}</p>
        </li>
        <li>
          <h3>检查权限并开始值班</h3>
          <p>在 App「权限与保活检查」中允许电话、通话记录、通知及所有文件访问权限（4/4 就绪）。点击「测试连接」确认返回 HTTP 200 后，返回首页点「开始值班」。网页顶栏显示「已连接」即可接收回拨。</p>
        </li>
        <li>
          <h3>验证回拨与录音</h3>
          <p>用授权的测试号码发起一次回拨，在手机确认拨号。值班期间，手机在挂断后自动上传能明确匹配的工作录音。未找到匹配时，请先检查系统通话录音，再在「通话」页处理。网页接听和挂断需要手机上的电话权限。</p>
        </li>
      </ol>
      <details>
        <summary>连接不上怎么处理</summary>
        <p>测试连接返回 HTTP 401 时，请核对 App 中的 X-API-Key 是否与本页一致。未绑定时先联系管理员在「工作手机管理」绑定设备编号。测试成功但网页仍离线时，核对设备编号并确认已点「开始值班」。锁屏收不到通知时，检查通知权限和系统后台限制。</p>
      </details>
    </div>
  </dialog>
</template>

<script setup>
import { onMounted, ref } from 'vue'

defineEmits(['close'])
defineProps({
  address: { type: String, default: '' },
  deviceId: { type: String, default: '' },
  apkAvailable: Boolean,
  credentialsRequired: Boolean,
  apiKey: { type: String, default: '' }
})
const dialog = ref(null)
const copyHint = ref('')

async function copyText(value, label) {
  try {
    await navigator.clipboard.writeText(value)
    copyHint.value = `已复制${label}`
  } catch {
    copyHint.value = `请选中${label}并手动复制`
  }
}

onMounted(() => dialog.value.showModal())
</script>
