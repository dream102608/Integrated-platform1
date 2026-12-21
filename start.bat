@echo off
setlocal EnableExtensions EnableDelayedExpansion
chcp 65001 >nul
cd /d "%~dp0"

rem 本机默认 java 是 JDK 8，后端必须使用 JDK 17。8080 常被其他程序占用，所以固定使用 8088。
set "JAVA_HOME=D:\DevEnv\jdk17"
set "PATH=%JAVA_HOME%\bin;D:\DevEnv\maven\bin;D:\node;%PATH%"
set "MYSQLD=D:\DevEnv\mysql8\bin\mysqld.exe"
set "MYSQL=D:\DevEnv\mysql8\bin\mysql.exe"
set "DATADIR=%TEMP%\platform-test-6bd429e3"
set "DB_PORT=33769"
set "DB_NAME=teaching"
set "APP_PORT=8088"
set "WEB_PORT=5173"

rem 在检查或更新数据库前确认应用可以启动，防止重复双击时再次运行迁移。
call :portbusy %APP_PORT%
if not errorlevel 1 (
  echo 后端端口 %APP_PORT% 已被占用。若平台已启动，直接打开 http://127.0.0.1:%WEB_PORT%
  pause
  exit /b 1
)
call :portbusy %WEB_PORT%
if not errorlevel 1 (
  echo 前端端口 %WEB_PORT% 已被占用。请先关闭旧的前端窗口。
  pause
  exit /b 1
)

if not exist "%JAVA_HOME%\bin\java.exe" (
  echo 未找到 JDK 17：%JAVA_HOME%
  pause
  exit /b 1
)
if not exist "%MYSQL%" (
  echo 未找到 MySQL：%MYSQL%
  pause
  exit /b 1
)
if not exist "frontend\node_modules" (
  echo 正在安装前端依赖...
  pushd frontend
  call npm install
  if errorlevel 1 (
    popd
    echo 前端依赖安装失败，请检查 npm 输出。
    pause
    exit /b 1
  )
  popd
)

call :portbusy %DB_PORT%
if errorlevel 1 (
  if not exist "%DATADIR%\mysql" (
    echo 未找到本机数据库目录：%DATADIR%
    echo 请先按 README 启动 MySQL，或保留现有 33769 测试库。
    pause
    exit /b 1
  )
  echo 正在启动 MySQL %DB_PORT% ...
  start "教学平台 MySQL" /min "%MYSQLD%" --no-defaults --basedir=D:\DevEnv\mysql8 --datadir="%DATADIR%" --port=%DB_PORT% --bind-address=127.0.0.1 --mysqlx=OFF
)

set /a WAIT=0
:waitdb
"%MYSQL%" --no-defaults --default-character-set=utf8mb4 -h127.0.0.1 -P%DB_PORT% -uroot -e "SELECT 1" >nul 2>&1
if not errorlevel 1 goto dbready
set /a WAIT+=1
if !WAIT! GEQ 30 (
  echo MySQL 启动超时。
  pause
  exit /b 1
)
ping -n 2 127.0.0.1 >nul
goto waitdb

:dbready
echo 正在检查业务数据库 %DB_NAME% ...
"%MYSQL%" --no-defaults --default-character-set=utf8mb4 -h127.0.0.1 -P%DB_PORT% -uroot -e "CREATE DATABASE IF NOT EXISTS %DB_NAME% CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
if errorlevel 1 goto sqlfail
call :needtable sys_org
if errorlevel 1 call :runsql "backend\src\main\resources\db\core\V001__identity.sql"
if errorlevel 1 goto sqlfail
call :needcolumn sys_user school_status
if errorlevel 1 call :runsql "backend\src\main\resources\db\core\V002__management.sql"
if errorlevel 1 goto sqlfail
call :needtable practice_project
if errorlevel 1 call :runsql "backend\src\main\resources\db\modules\practice\V003__practice.sql"
if errorlevel 1 goto sqlfail
call :needcolumn practice_project scope_org_id
if errorlevel 1 call :runsql "backend\src\main\resources\db\modules\practice\V008__project_scope.sql"
if errorlevel 1 goto sqlfail
call :needcolumn practice_participant student_org_id
if errorlevel 1 call :runsql "backend\src\main\resources\db\modules\practice\V009__participant_org.sql"
if errorlevel 1 goto sqlfail
call :needtable course
if errorlevel 1 call :runsql "backend\src\main\resources\db\modules\course\V004__course.sql"
if errorlevel 1 goto sqlfail
call :needcolumn course_attempt withdrawn_at
if errorlevel 1 call :runsql "backend\src\main\resources\db\modules\course\V005__withdrawal.sql"
if errorlevel 1 goto sqlfail
call :needtable sys_registration_invite
if errorlevel 1 call :runsql "backend\src\main\resources\db\core\V006__registration.sql"
if errorlevel 1 goto sqlfail
call :needcolumn sys_audit_log scope_org_id
if errorlevel 1 call :runsql "backend\src\main\resources\db\core\V010__audit_scope.sql"
if errorlevel 1 goto sqlfail
call :needtable sys_notification
if errorlevel 1 call :runsql "backend\src\main\resources\db\core\V011__notifications.sql"
if errorlevel 1 goto sqlfail
call :needcolumn course_lesson material_url
if errorlevel 1 call :runsql "backend\src\main\resources\db\modules\course\V007__lesson_material.sql"
if errorlevel 1 goto sqlfail
call :needtable practice_import_batch
if errorlevel 1 call :runsql "backend\src\main\resources\db\modules\practice\V011__external_hours.sql"
if errorlevel 1 goto sqlfail
call :needtable practice_external_hours
if errorlevel 1 goto sqlfail
call :needtable practice_import_row
if errorlevel 1 goto sqlfail
call :needtable course_question_bank
if errorlevel 1 call :runsql "backend\src\main\resources\db\modules\course\V012__question_bank.sql"
if errorlevel 1 goto sqlfail
call :needtable teaching_resource
if errorlevel 1 call :runsql "backend\src\main\resources\db\modules\resource\V013__teaching_resources.sql"
if errorlevel 1 goto sqlfail
call :needtable resource_usage_log
if errorlevel 1 goto sqlfail
call :needtable teaching_resource_course_link
if errorlevel 1 goto sqlfail
rem 迁移可能在多个 DDL 语句之间中断。只检查第一列不足以证明整个脚本执行成功。
call :needcolumn practice_project mode
if errorlevel 1 call :runsql "backend\src\main\resources\db\core\V014__archive_stats.sql"
if errorlevel 1 goto sqlfail
call :needcolumn practice_project leader_id
if errorlevel 1 call :runsql "backend\src\main\resources\db\core\V015__practice_enhance.sql"
if errorlevel 1 goto sqlfail
call :needtable sys_file
if errorlevel 1 goto sqlfail
call :needtable practice_award
if errorlevel 1 goto sqlfail
call :needcolumn course_award valid_enrollment
call :needcolumn course cover_url
if errorlevel 1 call :runsql "backend\src\main\resources\db\modules\course\V016__course_center.sql"
if errorlevel 1 goto sqlfail
rem 演示脚本在事务内检查是否为空库，非空时不更改已有账号和授权。
call :runsql "backend\src\main\resources\db\core\dev-seed.sql"
if errorlevel 1 goto sqlfail

echo 正在启动后端和前端，首次编译大约需要半分钟...
rem 子窗口直接继承这些变量。不要把 PATH 或带 & 的数据库地址拼进 start 命令，否则命令会被截断。
set "DB_URL=jdbc:mysql://127.0.0.1:%DB_PORT%/%DB_NAME%?characterEncoding=UTF-8&connectTimeout=2000"
set "DB_USERNAME=root"
set "DB_PASSWORD="
set "SERVER_ADDRESS=127.0.0.1"
set "SERVER_PORT=%APP_PORT%"
set "VITE_API_TARGET=http://127.0.0.1:%APP_PORT%"
start "教学平台后端" cmd /k "cd /d ""%~dp0."" && mvn -f backend\pom.xml spring-boot:run"
start "教学平台前端" cmd /k "cd /d ""%~dp0frontend"" && npm run dev -- --host 127.0.0.1 --port %WEB_PORT% --strictPort"

set /a WAIT=0
:waitapp
powershell -NoProfile -Command "try { $r = Invoke-RestMethod 'http://127.0.0.1:%WEB_PORT%/api/system/health' -TimeoutSec 2; if ($r.data.database -eq 'UP') { exit 0 } else { exit 1 } } catch { exit 1 }" >nul 2>&1
if not errorlevel 1 goto openweb
set /a WAIT+=1
if !WAIT! GEQ 45 (
  echo 前后端尚未就绪。请查看两个启动窗口中的报错。
  pause
  exit /b 1
)
ping -n 3 127.0.0.1 >nul
goto waitapp

:openweb
start "" "http://127.0.0.1:%WEB_PORT%/login"
echo.
echo 平台已启动：http://127.0.0.1:%WEB_PORT%/login
echo 演示账号 platform.admin、school.admin、college.admin、class.teacher、student.one
echo 初始密码 ChangeMe1，首次登录必须修改。请保留后端和前端两个窗口。
ping -n 6 127.0.0.1 >nul
exit /b 0

:portbusy
netstat -ano -p tcp | findstr /R /C:":%~1 .*LISTENING" >nul
exit /b %errorlevel%

:needtable
"%MYSQL%" --no-defaults --default-character-set=utf8mb4 -N -h127.0.0.1 -P%DB_PORT% -uroot -D%DB_NAME% -e "SHOW TABLES LIKE '%~1'" | findstr /I /X "%~1" >nul
if errorlevel 1 exit /b 1
exit /b 0

:needcolumn
"%MYSQL%" --no-defaults --default-character-set=utf8mb4 -N -h127.0.0.1 -P%DB_PORT% -uroot -D%DB_NAME% -e "SHOW COLUMNS FROM %~1 LIKE '%~2'" | findstr /I /B "%~2" >nul
if errorlevel 1 exit /b 1
exit /b 0

:runsql
echo 执行 %~1
"%MYSQL%" --no-defaults --default-character-set=utf8mb4 -h127.0.0.1 -P%DB_PORT% -uroot -D%DB_NAME% < "%~1"
exit /b %errorlevel%

:sqlfail
echo 数据库迁移失败或结构不完整，已停止启动。请对照 README 核对迁移，不要直接重建已有库。
pause
exit /b 1
