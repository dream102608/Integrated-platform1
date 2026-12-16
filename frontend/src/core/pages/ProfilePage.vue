<script setup>
import { ElMessage } from 'element-plus'
import { useRouter } from 'vue-router'
import { Key } from '@element-plus/icons-vue'
import { auth } from '../api'
import { activeGrant, identity, setIdentity, useAction } from '../session'
import UserFiles from '../components/UserFiles.vue'

const router = useRouter()
const { pending, error, run } = useAction()

function switchGrant(id) {
  run(async () => {
    setIdentity(await auth.grant(id))
    ElMessage.success(activeGrant.value ? `已切换至${activeGrant.value.roleName}` : '已切换当前身份')
    // 从新的授权重新进入工作台，不能复用切换前的范围统计和模块入口。
    await router.replace('/dashboard')
  })
}
</script>

<template>
  <section class="narrow panel">
    <div class="heading">
      <h1>我的身份</h1>
      <router-link to="/password" class="change"><Key aria-hidden="true" />修改密码</router-link>
    </div>
    <div class="account">
      <span class="avatar" aria-hidden="true">{{ identity.realName?.slice(0, 1) || '用' }}</span>
      <div>
        <h2>{{ identity.realName }}</h2>
        <p class="muted">用户名：{{ identity.username }}</p>
      </div>
    </div>
    <h2>角色与授权范围</h2>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-if="!identity.grants?.length" class="empty">暂无可用授权</p>
    <div v-for="grant in identity.grants" :key="grant.id" class="row">
      <div>
        <strong>{{ grant.roleName }}</strong>
        <p class="muted">{{ grant.orgName }}</p>
      </div>
      <span v-if="activeGrant && grant.id === activeGrant.id" class="badge success">当前身份</span>
      <el-button v-else :disabled="pending" @click="switchGrant(grant.id)">切换身份</el-button>
    </div>
  </section>
  <section class="narrow panel attachments">
    <UserFiles :user-id="identity.id" />
  </section>
</template>

<style scoped>
.change { display: flex; align-items: center; gap: 6px; }
.change svg { width: 18px; }
.account {
  display: flex;
  align-items: center;
  gap: 16px;
  border-radius: 12px;
  background: #eff7f4;
  padding: 22px;
  margin: 24px 0 32px;
}
.avatar {
  display: grid;
  place-items: center;
  flex: 0 0 50px;
  height: 50px;
  border-radius: 50%;
  background: var(--el-color-primary);
  color: #fff;
  font-size: 22px;
}
.row { justify-content: space-between; }
.row > div, .account > div { min-width: 0; overflow-wrap: anywhere; }
.attachments { margin-top: 20px; }
</style>
