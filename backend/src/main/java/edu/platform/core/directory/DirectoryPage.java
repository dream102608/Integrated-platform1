package edu.platform.core.directory;

import java.util.List;

record DirectoryPage(long total, List<Person> records) {
    /** editable 仅提示前端是否展示按钮，提交修改时服务端仍会重新查询全部授权。 */
    record Person(long id, String username, String realName, String mobile,
                  long orgId, String orgName, String studentNo, String schoolStatus,
                  String userStatus, List<String> roleCodes, boolean editable,
                  String major, String grade, Integer enrollmentYear) {
    }
}
