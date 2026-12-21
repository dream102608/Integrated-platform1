// 各方向独立提供 src/modules/<id>/routes.js，默认导出懒加载路由数组。
// glob 只匹配真实文件；未安装或移除整个模块时不会留下静态导入、空页面或菜单。
const definitions = import.meta.glob('../modules/*/routes.js', { eager: true, import: 'default' })
const enabled = {
  practice: import.meta.env.VITE_MODULE_PRACTICE_ENABLED !== 'false',
  course: import.meta.env.VITE_MODULE_COURSE_ENABLED !== 'false',
  resource: import.meta.env.VITE_MODULE_RESOURCE_ENABLED !== 'false',
}

export const moduleRoutes = Object.entries(enabled).flatMap(([moduleId, active]) => {
  const routes = active && definitions[`../modules/${moduleId}/routes.js`]
  if (!routes) return []
  return routes.map(route => ({ ...route, meta: { ...route.meta, moduleId } }))
})
