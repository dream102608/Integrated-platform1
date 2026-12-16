package edu.platform.core.file;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.xml.stream.XMLStreamException;
import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
import org.apache.poi.openxml4j.opc.PackageRelationshipTypes;
import org.apache.poi.util.XMLHelper;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** 扩展名只用于选择校验器；入库和下载时采用校验后的标准类型，不信任浏览器声明的 MIME。 */
enum FileFormat {
    PNG("image/png"),
    JPEG("image/jpeg"),
    PDF("application/pdf"),
    DOCX("application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private static final Pattern PDF_END = Pattern.compile("startxref\\s+(\\d{1,9})\\s+%%EOF\\s*\\z");
    final String contentType;

    FileFormat(String contentType) {
        this.contentType = contentType;
    }

    static FileFormat of(String name) {
        // 原名会显示在列表和下载响应头中，只接受单个文件名，不接收目录或控制字符。
        if (name == null || name.length() > 255 || name.lastIndexOf('.') < 1
                || name.contains("/") || name.contains("\\") || name.contains(":")
                || name.contains("\"") || name.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "附件名称无效或超过 255 个字符");
        }
        return switch (name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT)) {
            case "jpg", "jpeg" -> JPEG;
            case "png" -> PNG;
            case "pdf" -> PDF;
            case "docx" -> DOCX;
            case "xlsx" -> XLSX;
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "仅支持 PNG、JPEG、PDF、DOCX 和 XLSX 文件");
        };
    }

    void verify(byte[] bytes, Path path) {
        try {
            boolean matches = switch (this) {
                case PNG, JPEG -> matchesImage(bytes);
                case PDF -> matchesPdf(bytes);
                case DOCX, XLSX -> matchesOffice(path);
            };
            if (matches) return;
        } catch (IOException | InvalidFormatException | XMLStreamException | RuntimeException malformed) {
            // 第三方解析器对损坏文件可能抛出多种异常；不向调用方回显文件路径或内部错误。
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "附件内容损坏或与扩展名不符");
    }

    private boolean matchesImage(byte[] bytes) throws IOException {
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) return false;
            var reader = readers.next();
            try {
                if (!name().equalsIgnoreCase(reader.getFormatName())) return false;
                reader.setInput(input, true, true);
                // 实际解码以排除只有文件头的内容；按比例抽样，避免大图一次分配全部像素。
                int side = Math.max(reader.getWidth(0), reader.getHeight(0));
                int step = Math.max(1, side / 1024);
                var parameters = reader.getDefaultReadParam();
                parameters.setSourceSubsampling(step, step, 0, 0);
                return reader.read(0, parameters) != null;
            } finally {
                reader.dispose();
            }
        }
    }

    private static boolean matchesPdf(byte[] bytes) {
        // 只检查 PDF 的结构特征，不解析正文。交叉引用可以是传统表，也可以是 1.5 起的流对象。
        if (bytes.length < 9 || !new String(bytes, 0, 9, StandardCharsets.US_ASCII)
                .matches("%PDF-[12]\\.\\d\\s")) return false;
        int length = Math.min(bytes.length, 1024);
        var end = PDF_END.matcher(new String(bytes, bytes.length - length, length, StandardCharsets.US_ASCII));
        if (!end.find()) return false;
        int offset = Integer.parseInt(end.group(1));
        if (offset < 9 || offset >= bytes.length - length + end.start()) return false;
        String xref = new String(bytes, offset, Math.min(64, bytes.length - offset), StandardCharsets.US_ASCII);
        return xref.startsWith("xref") || xref.matches("(?s)\\d+\\s+\\d+\\s+obj\\b.*");
    }

    private boolean matchesOffice(Path path) throws IOException, InvalidFormatException, XMLStreamException {
        // 两类 Office 文件都是 ZIP。校验包关系、主部件类型和 XML 根节点，不能只判断 ZIP 签名。
        // 以只读方式打开落盘文件，避免 POI 重写原件或把整个压缩包解压进内存。
        try (var office = OPCPackage.open(path.toFile(), PackageAccess.READ)) {
            var parts = office.getPartsByRelationshipType(PackageRelationshipTypes.CORE_DOCUMENT);
            if (parts.isEmpty()) {
                parts = office.getPartsByRelationshipType(PackageRelationshipTypes.STRICT_CORE_DOCUMENT);
            }
            if (parts.size() != 1 || !(contentType + ".main+xml").equals(parts.get(0).getContentType())) {
                return false;
            }
            try (var stream = parts.get(0).getInputStream()) {
                var xml = XMLHelper.newXMLInputFactory().createXMLStreamReader(stream);
                try {
                    xml.nextTag();
                    return (this == DOCX ? "document" : "workbook").equals(xml.getLocalName());
                } finally {
                    xml.close();
                }
            }
        }
    }
}
