package edu.platform.core.system;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 导入 SQL 时如果客户端把 UTF-8 当成 Latin-1，中文会变成以 C3 开头的乱码。
 * 启动时按 MySQL latin1 的字节映射还原，只更新能还原成合法 UTF-8 的记录。
 */
@Component
class StoredTextRepair implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(StoredTextRepair.class);
    private static final Charset MYSQL_LATIN1 = Charset.forName("windows-1252");
    private static final String[][] COLUMNS = {
            {"sys_org", "org_name", "id"},
            {"sys_role", "role_name", "id"},
            {"sys_user", "real_name", "id"},
            {"practice_project", "title", "id"},
            {"practice_project", "description", "id"},
            {"course", "title", "id"},
            {"course", "description", "id"}
    };

    private final JdbcTemplate jdbc;

    StoredTextRepair(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        int repaired = repair();
        if (repaired > 0) {
            log.info("已纠正 {} 条因导入字符集错误而乱码的中文记录", repaired);
        }
    }

    int repair() {
        int repaired = 0;
        for (String[] column : COLUMNS) {
            if (!tableExists(column[0])) {
                continue;
            }
            try {
                var rows = jdbc.queryForList("""
                        SELECT %s AS id, %s AS value FROM %s
                        WHERE HEX(%s) LIKE '%%C3%%'
                        """.formatted(column[2], column[1], column[0], column[1]));
                for (var row : rows) {
                    String fixed = decode(String.valueOf(row.get("value")));
                    if (fixed == null) {
                        continue;
                    }
                    repaired += jdbc.update("UPDATE " + column[0] + " SET " + column[1] + " = ? WHERE "
                            + column[2] + " = ?", fixed, row.get("id"));
                }
            } catch (DataAccessException failure) {
                log.warn("跳过 {}.{} 的中文纠偏：{}", column[0], column[1], failure.getClass().getSimpleName());
            }
        }
        return repaired;
    }

    /** 能还原才返回新文本。正常中文、英文和无法确定的内容返回 null。 */
    static String decode(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        ByteBuffer bytes = ByteBuffer.allocate(value.length() * 3);
        for (int index = 0; index < value.length(); ) {
            int codePoint = value.codePointAt(index);
            index += Character.charCount(codePoint);
            if (codePoint <= 0xFF) {
                bytes.put((byte) codePoint);
                continue;
            }
            byte[] encoded = new String(Character.toChars(codePoint)).getBytes(MYSQL_LATIN1);
            if (encoded.length != 1 || !MYSQL_LATIN1.newEncoder().canEncode(Character.toChars(codePoint)[0])) {
                return null;
            }
            bytes.put(encoded);
        }
        bytes.flip();
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            String fixed = decoder.decode(bytes).toString();
            return fixed.equals(value) || fixed.contains("\uFFFD") ? null : fixed;
        } catch (CharacterCodingException invalid) {
            return null;
        }
    }

    private boolean tableExists(String table) {
        try {
            Integer count = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM information_schema.tables
                    WHERE table_schema = DATABASE() AND table_name = ?
                    """, Integer.class, table);
            return count != null && count == 1;
        } catch (DataAccessException failure) {
            log.warn("无法检查数据表，跳过中文纠偏：{}", failure.getClass().getSimpleName());
            return false;
        }
    }
}
