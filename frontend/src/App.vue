<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'

const currentView = ref('chat')
const modelConfigs = ref([])
const agents = ref([])
const sessions = ref([])
const selectedSessionId = ref('')
const messages = ref([])
const showJumpToLatest = ref(false)
const loading = ref(true)
const sending = ref(false)
const running = ref(false)
const statusText = ref('正在连接本地服务')
const statusKind = ref('muted')
const errorMessage = ref('')
const draft = ref('')
const rounds = ref(1)
const messageList = ref(null)
const editorType = ref('')
const editorOpen = ref(false)
const saving = ref(false)
const editorError = ref('')
const form = reactive({})

let eventSource
let errorTimer

const selectedSession = computed(() => sessions.value.find(item => item.id === selectedSessionId.value) || null)
const availableAgents = computed(() => agents.value.filter(agent => agent.enabled))
const currentParticipants = computed(() => {
  const ids = selectedSession.value?.agentIds || []
  return ids.map(id => agents.value.find(agent => agent.id === id)).filter(Boolean)
})
const canCreateSession = computed(() => availableAgents.value.length >= 2)

function showError(message) {
  errorMessage.value = message || '操作失败，请检查本机服务后重试。'
  clearTimeout(errorTimer)
  errorTimer = setTimeout(() => { errorMessage.value = '' }, 5200)
}

async function api(path, options = {}) {
  const response = await fetch(path, {
    ...options,
    headers: {
      ...(options.body ? { 'Content-Type': 'application/json' } : {}),
      ...options.headers,
    },
  })
  if (response.status === 204) return null
  const text = await response.text()
  let body
  try { body = text ? JSON.parse(text) : null } catch { body = text }
  if (!response.ok) {
    const message = body?.detail || body?.message || body?.title || body
    throw new Error(typeof message === 'string' ? message : `请求失败（${response.status}）`)
  }
  return body
}

async function loadResources() {
  loading.value = true
  try {
    const [models, people, chats] = await Promise.all([
      api('/api/model-configs'),
      api('/api/agents'),
      api('/api/sessions'),
    ])
    modelConfigs.value = models
    agents.value = people
    sessions.value = chats
    statusText.value = '本机服务已连接'
    statusKind.value = 'online'
    if (!selectedSessionId.value && chats.length) await selectSession(chats[0].id)
    else if (selectedSessionId.value && !chats.some(item => item.id === selectedSessionId.value)) {
      await selectSession(chats[0]?.id || '')
    }
  } catch (error) {
    statusText.value = '无法连接本机服务'
    statusKind.value = 'offline'
    showError(error.message)
  } finally {
    loading.value = false
  }
}

function closeEvents() {
  if (eventSource) {
    eventSource.close()
    eventSource = undefined
  }
}

function isNearBottom() {
  const element = messageList.value
  return !element || element.scrollHeight - element.scrollTop - element.clientHeight < 88
}

function onMessageScroll() {
  if (isNearBottom()) showJumpToLatest.value = false
}

function upsertMessage(message, forceScroll = false) {
  const wasNearBottom = isNearBottom()
  const index = messages.value.findIndex(item => item.id === message.id)
  if (index >= 0) messages.value.splice(index, 1, message)
  else messages.value.push(message)
  messages.value.sort((left, right) => left.sequence - right.sequence)
  if (forceScroll || wasNearBottom) scrollToLatest()
  else showJumpToLatest.value = true
}

function connectEvents(sessionId) {
  closeEvents()
  if (!sessionId) return
  eventSource = new EventSource(`/api/sessions/${sessionId}/events`)
  eventSource.addEventListener('message.created', event => {
    try { upsertMessage(JSON.parse(event.data)) } catch { /* Ignore malformed events and keep the stream alive. */ }
  })
  eventSource.addEventListener('discussion.started', () => {
    running.value = true
    statusText.value = 'Agent 正在依次讨论'
    statusKind.value = 'working'
  })
  eventSource.addEventListener('discussion.completed', () => {
    running.value = false
    statusText.value = '本轮讨论已完成'
    statusKind.value = 'online'
  })
  eventSource.addEventListener('discussion.failed', event => {
    running.value = false
    statusText.value = '讨论未完成'
    statusKind.value = 'offline'
    try { showError(JSON.parse(event.data).message) } catch { showError('讨论未完成，请检查模型配置。') }
  })
  eventSource.onopen = () => {
    if (!running.value) {
      statusText.value = '本机服务已连接'
      statusKind.value = 'online'
    }
  }
  eventSource.onerror = () => {
    if (!running.value) {
      statusText.value = '实时连接恢复中'
      statusKind.value = 'muted'
    }
  }
}

async function selectSession(sessionId) {
  selectedSessionId.value = sessionId
  messages.value = []
  running.value = false
  closeEvents()
  if (!sessionId) return
  try {
    const history = await api(`/api/sessions/${sessionId}/messages`)
    messages.value = history
    connectEvents(sessionId)
    await scrollToLatest()
  } catch (error) {
    showError(error.message)
  }
}

async function scrollToLatest() {
  await nextTick()
  if (messageList.value) messageList.value.scrollTop = messageList.value.scrollHeight
  showJumpToLatest.value = false
}

async function sendMessage() {
  const content = draft.value.trim()
  if (!content || !selectedSessionId.value || sending.value || running.value) return
  sending.value = true
  draft.value = ''
  try {
    const created = await api(`/api/sessions/${selectedSessionId.value}/messages`, {
      method: 'POST', body: JSON.stringify({ content }),
    })
    upsertMessage(created, true)
    running.value = true
    statusText.value = '正在启动 Agent'
    statusKind.value = 'working'
    await api(`/api/sessions/${selectedSessionId.value}/runs`, {
      method: 'POST', body: JSON.stringify({ rounds: Number(rounds.value) }),
    })
  } catch (error) {
    running.value = false
    showError(error.message)
    statusText.value = '本轮未能启动'
    statusKind.value = 'offline'
  } finally {
    sending.value = false
  }
}

function onComposerKeydown(event) {
  if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
    event.preventDefault()
    sendMessage()
  }
}

function openModelEditor(item = null) {
  Object.assign(form, item ? { ...item, apiKey: '' } : {
    id: '', name: '', provider: 'OpenAI-compatible', modelName: '', baseUrl: 'https://api.openai.com/v1', apiKey: '', enabled: true,
  })
  editorType.value = 'model'
  editorError.value = ''
  editorOpen.value = true
}

function openAgentEditor(item = null) {
  Object.assign(form, item ? { ...item } : {
    id: '', name: '', systemPrompt: '', modelConfigId: modelConfigs.value.find(config => config.enabled)?.id || '', enabled: true,
  })
  editorType.value = 'agent'
  editorError.value = ''
  editorOpen.value = true
}

function openSessionEditor() {
  Object.assign(form, { id: '', title: '', agentIds: [] })
  editorType.value = 'session'
  editorError.value = ''
  editorOpen.value = true
}

function openRenameSession() {
  if (!selectedSession.value) return
  Object.assign(form, { id: selectedSession.value.id, title: selectedSession.value.title })
  editorType.value = 'rename'
  editorError.value = ''
  editorOpen.value = true
}

async function saveEditor() {
  saving.value = true
  editorError.value = ''
  try {
    if (editorType.value === 'model') {
      const payload = {
        name: form.name,
        provider: form.provider,
        modelName: form.modelName,
        baseUrl: form.baseUrl,
        apiKey: form.apiKey || (form.id ? '********' : ''),
        enabled: form.enabled,
      }
      const saved = await api(form.id ? `/api/model-configs/${form.id}` : '/api/model-configs', {
        method: form.id ? 'PUT' : 'POST', body: JSON.stringify(payload),
      })
      const index = modelConfigs.value.findIndex(item => item.id === saved.id)
      if (index >= 0) modelConfigs.value.splice(index, 1, saved)
      else modelConfigs.value.unshift(saved)
    } else if (editorType.value === 'agent') {
      const payload = {
        name: form.name, systemPrompt: form.systemPrompt, modelConfigId: form.modelConfigId, enabled: form.enabled,
      }
      const saved = await api(form.id ? `/api/agents/${form.id}` : '/api/agents', {
        method: form.id ? 'PUT' : 'POST', body: JSON.stringify(payload),
      })
      const index = agents.value.findIndex(item => item.id === saved.id)
      if (index >= 0) agents.value.splice(index, 1, saved)
      else agents.value.unshift(saved)
    } else if (editorType.value === 'session') {
      const saved = await api('/api/sessions', {
        method: 'POST', body: JSON.stringify({ title: form.title, agentIds: form.agentIds }),
      })
      sessions.value.unshift(saved)
      editorOpen.value = false
      currentView.value = 'chat'
      await selectSession(saved.id)
      return
    } else {
      const saved = await api(`/api/sessions/${form.id}`, {
        method: 'PUT', body: JSON.stringify({ title: form.title }),
      })
      const index = sessions.value.findIndex(item => item.id === saved.id)
      if (index >= 0) sessions.value.splice(index, 1, saved)
    }
    editorOpen.value = false
  } catch (error) {
    editorError.value = error.message
  } finally {
    saving.value = false
  }
}

async function deleteModel(item) {
  if (!window.confirm(`删除模型配置“${item.name}”？`)) return
  try {
    await api(`/api/model-configs/${item.id}`, { method: 'DELETE' })
    modelConfigs.value = modelConfigs.value.filter(config => config.id !== item.id)
  } catch (error) { showError(error.message) }
}

async function deleteAgent(item) {
  if (!window.confirm(`删除 Agent“${item.name}”？`)) return
  try {
    await api(`/api/agents/${item.id}`, { method: 'DELETE' })
    agents.value = agents.value.filter(agent => agent.id !== item.id)
  } catch (error) { showError(error.message) }
}

async function deleteSession(item) {
  if (!window.confirm(`删除讨论“${item.title}”？聊天记录会移入本地回收目录。`)) return
  try {
    await api(`/api/sessions/${item.id}`, { method: 'DELETE' })
    sessions.value = sessions.value.filter(session => session.id !== item.id)
    if (selectedSessionId.value === item.id) await selectSession(sessions.value[0]?.id || '')
  } catch (error) { showError(error.message) }
}

function modelName(id) {
  return modelConfigs.value.find(config => config.id === id)?.name || '模型配置缺失'
}

function agentName(id) {
  return agents.value.find(agent => agent.id === id)?.name || 'Agent'
}

function shortDate(value) {
  if (!value) return ''
  return new Intl.DateTimeFormat('zh-CN', { month: 'short', day: 'numeric' }).format(new Date(value))
}

function messageTime(value) {
  return value ? new Intl.DateTimeFormat('zh-CN', { hour: '2-digit', minute: '2-digit' }).format(new Date(value)) : ''
}

onMounted(loadResources)
onBeforeUnmount(() => {
  closeEvents()
  clearTimeout(errorTimer)
})
</script>

<template>
  <div class="app-shell">
    <aside class="rail">
      <div class="brand-mark">AI</div>
      <div class="rail-divider"></div>
      <button class="rail-button" :class="{ active: currentView === 'chat' }" :aria-current="currentView === 'chat' ? 'page' : undefined" aria-label="讨论" @click="currentView = 'chat'">
        <span class="rail-icon">◌</span><span>讨论</span>
      </button>
      <button class="rail-button" :class="{ active: currentView === 'agents' }" :aria-current="currentView === 'agents' ? 'page' : undefined" aria-label="Agent 管理" @click="currentView = 'agents'">
        <span class="rail-icon">✳</span><span>Agent</span>
      </button>
      <button class="rail-button" :class="{ active: currentView === 'models' }" :aria-current="currentView === 'models' ? 'page' : undefined" aria-label="模型配置" @click="currentView = 'models'">
        <span class="rail-icon">⌘</span><span>模型</span>
      </button>
    </aside>

    <main class="main-area">
      <header class="topbar">
        <div class="breadcrumb"><span>工作空间</span><span class="crumb-divider">/</span><strong>{{ currentView === 'chat' ? '讨论' : currentView === 'agents' ? 'Agent 管理' : '模型配置' }}</strong></div>
        <div class="connection-pill" :class="statusKind"><span class="status-dot"></span>{{ statusText }}</div>
      </header>

      <section v-if="currentView === 'chat'" class="discussion-layout">
        <aside class="session-sidebar">
          <div class="sidebar-heading">
            <div><h1>讨论</h1></div>
            <button class="icon-button add-session" :disabled="!canCreateSession" aria-label="新建讨论" title="新建讨论" @click="openSessionEditor">＋</button>
          </div>
          <button class="new-discussion-button" :disabled="!canCreateSession" @click="openSessionEditor"><span>＋</span> 新建讨论</button>
          <div class="session-section-label"><span>最近讨论</span><span class="session-count">{{ sessions.length }}</span></div>
          <div class="session-list">
            <div v-for="session in sessions" :key="session.id" class="session-item-wrap">
              <button class="session-item" :class="{ selected: selectedSessionId === session.id }" :aria-current="selectedSessionId === session.id ? 'page' : undefined" @click="selectSession(session.id)">
                <span class="session-symbol" aria-hidden="true">◌</span>
                <span class="session-copy"><strong>{{ session.title }}</strong><small>{{ shortDate(session.updatedAt) }} · {{ session.agentIds.length }} 位 Agent</small></span>
              </button>
              <span class="session-actions">
                <button class="tiny-button" aria-label="重命名讨论" title="重命名" @click="selectedSessionId = session.id; openRenameSession()">···</button>
                <button class="tiny-button danger-text" aria-label="删除讨论" title="删除" @click="deleteSession(session)">×</button>
              </span>
            </div>
            <div v-if="!sessions.length && !loading" class="sidebar-empty">还没有讨论<br />创建一场新的对话吧。</div>
          </div>
        </aside>

        <section class="chat-panel">
          <template v-if="selectedSession">
            <header class="chat-header">
              <div class="chat-title-area"><div class="chat-title-line"><h2>{{ selectedSession.title }}</h2><button class="tiny-button rename-button" aria-label="重命名讨论" title="重命名" @click="openRenameSession">✎</button></div><div class="participant-row"><span v-for="(agent, index) in currentParticipants" :key="agent.id" class="participant-chip"><i :class="`avatar-tone-${index % 4}`" aria-hidden="true">{{ agent.name.slice(0, 1) }}</i><strong>{{ agent.name }}</strong><b>{{ modelName(agent.modelConfigId) }}</b></span></div></div>
              <div class="chat-status" :class="statusKind"><span class="status-dot"></span>{{ running ? '正在讨论' : '串行交流' }}</div>
            </header>

            <div ref="messageList" class="message-list" role="log" aria-label="讨论消息" aria-live="polite" @scroll="onMessageScroll">
              <div v-if="!messages.length" class="chat-welcome">
                <div class="welcome-mark" aria-hidden="true"><span></span><span></span></div>
                <h2>先抛出一个问题</h2>
                <p>{{ currentParticipants.map(agent => agent.name).join('、') }}会按顺序给出各自的判断。</p>
                <div class="suggestion-row"><button @click="draft = '请分别分析这个问题的关键因素，并指出最值得优先验证的一点。'">分析关键因素 <span aria-hidden="true">↗</span></button><button @click="draft = '请先给出各自的方案，再比较优缺点并形成一个建议。'">比较不同方案 <span aria-hidden="true">↗</span></button></div>
              </div>
              <template v-else>
                <div class="timeline-note"><span></span>讨论记录 · {{ messages.length }} 条发言<span></span></div>
                <article v-for="message in messages" :key="message.id" class="message-row" :class="[
                  message.role === 'USER' ? 'user-row' : 'agent-row',
                  message.role === 'AGENT' ? `agent-row-${Math.max(0, currentParticipants.findIndex(agent => agent.id === message.agentId) % 4)}` : '',
                ]">
                  <div v-if="message.role === 'AGENT'" class="message-avatar" :class="`avatar-tone-${Math.max(0, currentParticipants.findIndex(agent => agent.id === message.agentId) % 4)}`" aria-hidden="true">{{ agentName(message.agentId).slice(0, 1) }}</div>
                  <div class="message-content-wrap">
                    <div class="message-meta"><strong>{{ message.role === 'USER' ? '你' : agentName(message.agentId) }}</strong><span>{{ messageTime(message.createdAt) }}</span></div>
                    <div class="message-bubble" :class="message.role === 'USER' ? 'user-bubble' : 'agent-bubble'">{{ message.content }}</div>
                  </div>
                  <div v-if="message.role === 'USER'" class="message-avatar user-avatar" aria-hidden="true">我</div>
                </article>
                <div v-if="running" class="thinking-row" aria-label="Agent 正在组织回复"><div class="thinking-avatar" aria-hidden="true">✦</div><div><span class="thinking-label">Agent 正在组织回复</span><span class="typing-dots" aria-hidden="true"><i></i><i></i><i></i></span></div></div>
              </template>
              <button v-if="showJumpToLatest" class="jump-latest" @click="scrollToLatest">有新发言 · 回到底部 <span aria-hidden="true">↓</span></button>
            </div>

            <footer class="composer-area">
              <div v-if="!currentParticipants.length" class="inline-warning">当前 Agent 不可用，请先在 Agent 管理中检查配置。</div>
              <div class="composer-box">
                <textarea v-model="draft" :disabled="running || sending" aria-label="发送给 Agent 的问题" rows="2" maxlength="20000" placeholder="输入一个问题或话题…" @keydown="onComposerKeydown"></textarea>
                <div class="composer-bottom"><div class="composer-hint"><span>↵</span> 发送 <span class="hint-gap">⇧ ↵</span> 换行</div><div class="composer-controls"><label class="rounds-control">轮数 <select v-model="rounds" :disabled="running || sending"><option v-for="number in 5" :key="number" :value="number">{{ number }} 轮</option></select></label><button class="send-button" :disabled="!draft.trim() || running || sending || !currentParticipants.length" @click="sendMessage"><span v-if="running || sending" class="button-spinner"></span><span v-else>发送</span><b v-if="!running && !sending">↑</b></button></div></div>
              </div>
              <p class="composer-disclaimer">AI 的回答可能不准确，请结合实际情况判断。你的对话保存在本机。</p>
            </footer>
          </template>
          <div v-else class="empty-chat">
            <div class="empty-chat-symbol">◌</div><h2>{{ canCreateSession ? '开启一场新的讨论' : '先准备两位 Agent' }}</h2><p>{{ canCreateSession ? '选择参与者，让他们围绕你的问题依次交流。' : '添加模型配置，并创建至少两个 Agent，就可以开始讨论。' }}</p>
            <button v-if="canCreateSession" class="primary-button" @click="openSessionEditor">创建讨论 <span>→</span></button>
            <div v-else class="empty-actions"><button @click="currentView = 'models'">添加模型配置</button><button @click="currentView = 'agents'">管理 Agent</button></div>
          </div>
        </section>
      </section>

      <section v-else-if="currentView === 'models'" class="management-view">
        <div class="management-heading"><div><h1>模型配置</h1><p>管理模型服务连接。密钥只保存在本机，读取时会自动隐藏。</p></div><button class="primary-button" @click="openModelEditor()"><span>＋</span> 添加模型</button></div>
        <div v-if="!modelConfigs.length" class="empty-management"><div class="empty-icon">⌘</div><h2>还没有模型配置</h2><p>添加一个 OpenAI 兼容的模型服务，之后可以分配给不同 Agent。</p><button class="primary-button" @click="openModelEditor()">添加第一个模型 <span>→</span></button></div>
        <div v-else class="model-grid">
          <article v-for="model in modelConfigs" :key="model.id" class="model-card">
            <div class="model-card-top"><div class="provider-mark">{{ model.provider.slice(0, 1).toUpperCase() }}</div><span class="enabled-badge" :class="model.enabled ? 'enabled' : 'disabled'"><i></i>{{ model.enabled ? '已启用' : '已停用' }}</span></div>
            <h2>{{ model.name }}</h2><p class="model-provider">{{ model.provider }} <span>·</span> {{ model.modelName }}</p>
            <div class="model-details"><div><span>API 地址</span><strong>{{ model.baseUrl }}</strong></div><div><span>API 密钥</span><strong class="key-mask">{{ model.apiKey || '未设置' }}</strong></div></div>
            <div class="card-actions"><button @click="openModelEditor(model)">编辑配置</button><button class="danger-text" @click="deleteModel(model)">删除</button></div>
          </article>
        </div>
      </section>

      <section v-else class="management-view">
        <div class="management-heading"><div><h1>Agent 管理</h1><p>为每个 Agent 设置专属角色、提示词和模型服务。</p></div><button class="primary-button" :disabled="!modelConfigs.length" @click="openAgentEditor()"><span>＋</span> 新建 Agent</button></div>
        <div v-if="!agents.length" class="empty-management"><div class="empty-icon">✳</div><h2>还没有 Agent</h2><p>{{ modelConfigs.length ? '创建不同角色的 Agent，让讨论拥有更多视角。' : '请先添加模型配置，再创建 Agent。' }}</p><button v-if="modelConfigs.length" class="primary-button" @click="openAgentEditor()">创建第一个 Agent <span>→</span></button><button v-else class="primary-button" @click="currentView = 'models'">前往添加模型 <span>→</span></button></div>
        <div v-else class="agent-grid">
          <article v-for="(agent, index) in agents" :key="agent.id" class="agent-card">
            <div class="agent-card-heading"><div class="large-avatar" :class="`avatar-tone-${index % 4}`">{{ agent.name.slice(0, 1) }}</div><span class="enabled-badge" :class="agent.enabled ? 'enabled' : 'disabled'"><i></i>{{ agent.enabled ? '可参与讨论' : '已停用' }}</span></div>
            <h2>{{ agent.name }}</h2><div class="agent-model"><span class="mini-model-icon">⌘</span>{{ modelName(agent.modelConfigId) }}</div>
            <p class="agent-prompt">{{ agent.systemPrompt }}</p>
            <div class="card-actions"><button @click="openAgentEditor(agent)">编辑 Agent</button><button class="danger-text" @click="deleteAgent(agent)">删除</button></div>
          </article>
        </div>
      </section>
    </main>

    <div v-if="editorOpen" class="modal-backdrop" @click.self="editorOpen = false">
      <section class="editor-modal" role="dialog" aria-modal="true" aria-labelledby="editor-title">
        <header class="modal-header"><div><h2 id="editor-title">{{ editorType === 'model' ? (form.id ? '编辑模型配置' : '添加模型配置') : editorType === 'agent' ? (form.id ? '编辑 Agent' : '创建 Agent') : editorType === 'rename' ? '重命名讨论' : '创建讨论' }}</h2></div><button class="icon-button" aria-label="关闭" title="关闭" @click="editorOpen = false">×</button></header>
        <form class="editor-form" @submit.prevent="saveEditor">
          <template v-if="editorType === 'model'">
            <label>配置名称<input v-model="form.name" required maxlength="100" placeholder="例如：我的 DeepSeek" /></label>
            <div class="form-row"><label>服务商<input v-model="form.provider" required maxlength="100" placeholder="OpenAI-compatible" /></label><label>模型名称<input v-model="form.modelName" required maxlength="200" placeholder="填写服务商提供的模型 ID" /><small>DeepSeek 当前模型示例：deepseek-flash。</small></label></div>
            <label>API 地址<input v-model="form.baseUrl" required maxlength="2048" placeholder="https://api.example.com/v1" /><small>填服务商给出的基础地址；程序会补上 /chat/completions。</small></label>
            <label>API 密钥<input v-model="form.apiKey" type="password" :required="!form.id" autocomplete="new-password" :placeholder="form.id ? '留空以保留现有密钥' : '粘贴 API 密钥'" /><small v-if="form.id">保存后的密钥不会再次显示；留空会沿用现有密钥。</small></label>
            <label class="toggle-field"><span><strong>启用此配置</strong><small>停用后，使用该配置的 Agent 无法发起新回复。</small></span><input v-model="form.enabled" type="checkbox" /></label>
          </template>
          <template v-else-if="editorType === 'agent'">
            <label>Agent 名称<input v-model="form.name" required maxlength="100" placeholder="例如：务实的产品经理" /></label>
            <label>模型配置<select v-model="form.modelConfigId" required><option disabled value="">选择模型配置</option><option v-for="model in modelConfigs" :key="model.id" :value="model.id" :disabled="!model.enabled">{{ model.name }} · {{ model.modelName }}{{ model.enabled ? '' : '（已停用）' }}</option></select></label>
            <label>角色提示词<textarea v-model="form.systemPrompt" required rows="6" placeholder="说明这个 Agent 的角色、表达风格和分析重点…"></textarea></label>
            <label class="toggle-field"><span><strong>允许参与讨论</strong><small>停用后，新建讨论时无法选择该 Agent。</small></span><input v-model="form.enabled" type="checkbox" /></label>
          </template>
          <template v-else-if="editorType === 'session'">
            <label>讨论名称<input v-model="form.title" required maxlength="200" placeholder="给这场讨论起个名字" /></label>
            <div class="field-label">选择参与的 Agent <small>至少选择两位，发言将按列表顺序依次进行。</small></div>
            <label v-for="(agent, index) in availableAgents" :key="agent.id" class="choice-card"><input v-model="form.agentIds" type="checkbox" :value="agent.id" /><span class="choice-avatar" :class="`avatar-tone-${index % 4}`">{{ agent.name.slice(0, 1) }}</span><span class="choice-copy"><strong>{{ agent.name }}</strong><small>{{ modelName(agent.modelConfigId) }}</small></span><span class="choice-check">✓</span></label>
          </template>
          <template v-else>
            <label>讨论名称<input v-model="form.title" required maxlength="200" /></label>
          </template>
          <p v-if="editorError" class="form-error">{{ editorError }}</p>
          <footer class="modal-actions"><button type="button" class="secondary-button" @click="editorOpen = false">取消</button><button type="submit" class="primary-button" :disabled="saving || (editorType === 'session' && form.agentIds.length < 2)">{{ saving ? '保存中…' : editorType === 'session' ? '创建讨论' : editorType === 'rename' ? '保存名称' : '保存' }} <span v-if="!saving">→</span></button></footer>
        </form>
      </section>
    </div>

    <Transition name="toast"><div v-if="errorMessage" class="toast-message"><span>!</span>{{ errorMessage }}<button @click="errorMessage = ''">×</button></div></Transition>
  </div>
</template>
