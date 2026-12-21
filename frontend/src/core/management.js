// 角色和归属组织必须成对选择，禁止拿教师的班级去创建学院管理员。
export const roleNames = {
  PLATFORM_ADMIN: '平台超级管理员', SCHOOL_ADMIN: '学校管理员',
  COLLEGE_ADMIN: '学院管理员', TEACHER: '班级教师', STUDENT: '学生',
}
export const creatableRoles = {
  PLATFORM_ADMIN: ['PLATFORM_ADMIN', 'SCHOOL_ADMIN', 'COLLEGE_ADMIN', 'TEACHER', 'STUDENT'],
  SCHOOL_ADMIN: ['COLLEGE_ADMIN', 'TEACHER', 'STUDENT'],
  COLLEGE_ADMIN: ['TEACHER', 'STUDENT'],
}
export const roleOrgTypes = {
  PLATFORM_ADMIN: 'PLATFORM',
  SCHOOL_ADMIN: 'SCHOOL', COLLEGE_ADMIN: 'COLLEGE', TEACHER: 'CLASS', STUDENT: 'CLASS',
}
export const orgNames = { PLATFORM: '平台', SCHOOL: '学校', COLLEGE: '学院', CLASS: '班级' }
export const childTypes = { PLATFORM: 'SCHOOL', SCHOOL: 'COLLEGE', COLLEGE: 'CLASS' }
export const schoolStatuses = { IN_SCHOOL: '在校', LEFT: '离校' }
export const accountStatuses = { ACTIVE: '已启用', DISABLED: '已停用' }

// 接口按 ID 排序，换院后父节点可能排在子节点之后。先把所有节点建索引，
// 再挂接子节点；父节点不在授权范围内时，当前节点就是本次可见树的根。
export function buildOrgTree(records) {
  const nodes = new Map(records.map(org => [org.id, { ...org, children: [] }]))
  const roots = []
  for (const node of nodes.values()) {
    const parent = nodes.get(node.parentId)
    if (parent) parent.children.push(node)
    else roots.push(node)
  }
  return roots
}

// 树、换院和人员表单共用同样的顺序与路径。同名班级通过上级路径和编码区分；
// 折叠只影响树的显示，表单选项始终来自完整授权范围。
export function orgRows(roots, collapsed = new Set()) {
  const rows = []
  function visit(node, depth, prefix) {
    const path = `${prefix}${node.orgName}（${node.orgCode}）`
    rows.push({ ...node, depth, path })
    if (collapsed.has(node.id)) return
    const nextPrefix = node.orgType === 'PLATFORM' ? '' : `${path} / `
    for (const child of node.children) visit(child, depth + 1, nextPrefix)
  }
  for (const root of roots) visit(root, 0, '')
  return rows
}
