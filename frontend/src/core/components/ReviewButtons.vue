<script setup>
import { ref } from 'vue'

defineProps({ pending: Boolean })
const emit = defineEmits(['decide'])
const rejecting = ref(false)
const reason = ref('')
</script>

<template>
  <form v-if="rejecting" @submit.prevent="emit('decide', { approved: false, reason: reason.trim() })">
    <label>驳回原因
      <el-input v-model="reason" maxlength="500" type="textarea" placeholder="说明需要修改的内容" />
    </label>
    <el-button :disabled="pending" @click="rejecting = false">取消</el-button>
    <el-button type="danger" native-type="submit" :disabled="!reason.trim() || pending">确认驳回</el-button>
  </form>
  <div v-else class="module-buttons">
    <el-button type="primary" :disabled="pending" @click="emit('decide', { approved: true })">审核通过</el-button>
    <el-button type="danger" plain :disabled="pending" @click="rejecting = true">驳回</el-button>
  </div>
</template>
