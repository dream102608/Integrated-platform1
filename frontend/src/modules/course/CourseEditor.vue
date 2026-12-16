<script setup>
import { computed } from 'vue'

const props = defineProps({ form: Object })
const types = { SINGLE: '单选题', MULTIPLE: '多选题', BOOLEAN: '判断题', TEXT: '主观题' }
const total = computed(() => props.form.questions.reduce((sum, q) => sum + Number(q.points), 0))

function addLesson() {
  const lessons = props.form.lessons
  lessons.push({ chapter: lessons.at(-1).chapter, title: '', url: '', duration: null, required: true })
}
function addQuestion() {
  props.form.questions.push({ type: 'SINGLE', prompt: '', options: ['', ''], answer: '', points: null })
}
function changeType(q) {
  q.answer = ''
  q.options = q.type === 'TEXT' ? [] : q.type === 'BOOLEAN' ? ['正确', '错误'] : ['', '']
}
</script>

<template>
  <div class="heading">
    <h2>章节与课时</h2>
    <el-button :disabled="form.lessons.length >= 50" @click="addLesson">添加课时</el-button>
  </div>
  <p class="muted">按下列顺序发布。填写浏览器可播放的视频直链和实际秒数，至少设置一个必修课时。</p>
  <section v-for="(lesson, i) in form.lessons" :key="i" class="module-block">
    <div class="heading">
      <strong>课时 {{ i + 1 }}</strong>
      <el-button link type="danger" :disabled="form.lessons.length === 1" @click="form.lessons.splice(i, 1)">移除课时</el-button>
    </div>
    <div class="module-fields">
      <label>章节<input class="field" required maxlength="100" v-model.trim="lesson.chapter" /></label>
      <label>课时名称<input class="field" required maxlength="100" v-model.trim="lesson.title" /></label>
      <label>时长（秒）<input class="field" required type="number" min="1" max="86400" v-model.number="lesson.duration" /></label>
    </div>
    <label>视频地址<input class="field" required type="url" maxlength="1024" v-model.trim="lesson.url" placeholder="https://" /></label>
    <label><input type="checkbox" v-model="lesson.required" /> 必修课时</label>
  </section>
  <div class="heading">
    <h2>结课试卷 · 当前共 {{ total }} / 100 分</h2>
    <el-button :disabled="form.questions.length >= 100" @click="addQuestion">添加试题</el-button>
  </div>
  <label>及格线<input class="field" type="number" required min="1" max="100" v-model.number="form.passScore" /></label>
  <section v-for="(q, i) in form.questions" :key="i" class="module-block">
    <div class="heading">
      <strong>第 {{ i + 1 }} 题</strong>
      <el-button link type="danger" :disabled="form.questions.length === 1" @click="form.questions.splice(i, 1)">移除试题</el-button>
    </div>
    <div class="module-fields">
      <label>题型<select class="field" v-model="q.type" @change="changeType(q)">
        <option v-for="(name, type) in types" :key="type" :value="type">{{ name }}</option>
      </select></label>
      <label>分值<input class="field" required min="1" max="100" type="number" v-model.number="q.points" /></label>
    </div>
    <label>题目<textarea class="field" required maxlength="1000" v-model.trim="q.prompt" /></label>
    <div class="module-fields">
      <label v-for="(_, n) in q.options" :key="n">选项 {{ 'ABCDEFGH'[n] }}
        <input class="field" v-model.trim="q.options[n]" required maxlength="300" :readonly="q.type === 'BOOLEAN'" />
      </label>
    </div>
    <div class="module-buttons" v-if="['SINGLE','MULTIPLE'].includes(q.type)">
      <el-button :disabled="q.options.length >= 8" @click="q.options.push('')">添加选项</el-button>
      <el-button :disabled="q.options.length <= 2" @click="q.options.pop(); q.answer = ''">移除末项</el-button>
    </div>
    <label v-if="q.type !== 'TEXT'">正确答案（{{ q.type === 'MULTIPLE' ? '按字母顺序填写，例如 AC' : '填写选项字母，例如 A' }}）
      <input class="field" v-model.trim="q.answer" required pattern="[A-H]+" :maxlength="q.type === 'MULTIPLE' ? q.options.length : 1" />
    </label>
  </section>
  <p v-if="total !== 100" class="notice">试卷总分应为 100 分，请调整各题分值。</p>
</template>
