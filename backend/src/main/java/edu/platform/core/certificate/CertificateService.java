package edu.platform.core.certificate;

import edu.platform.core.auth.Access;
import edu.platform.core.certificate.CertificateMapper.Row;
import edu.platform.core.org.OrgScope;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
class CertificateService {
    record CertificateView(String certificateNo, String type, String studentName, String studentNo,
                           String title, BigDecimal hours, LocalDateTime issuedAt, Integer score,
                           LocalDateTime revokedAt, boolean valid, String issuer) {}
    record Page(long total, List<CertificateView> records) {}

    private final CertificateMapper mapper;
    private final OrgScope scope;

    CertificateService(CertificateMapper mapper, OrgScope scope) {
        this.mapper = mapper;
        this.scope = scope;
    }

    Page page(Access actor, int page, int size, String type, String keyword) {
        if (page < 1 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "页码须从 1 开始，每页数量为 1 至 100");
        }
        boolean student = "STUDENT".equals(actor.roleCode());
        Long selfId = student ? actor.userId() : null;
        List<Long> orgIds = student ? List.of() : scope.ids(actor);
        String key = keyword == null ? "" : keyword.strip();
        String filterType = type == null ? "" : type.strip().toUpperCase();
        if (!filterType.isEmpty() && !Set.of("PRACTICE", "COURSE").contains(filterType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "证书类型只能是 PRACTICE 或 COURSE");
        }
        long total = mapper.count(selfId, orgIds, filterType, key);
        long offset = (page - 1L) * size;
        if (offset >= total) return new Page(total, List.of());
        return new Page(total, mapper.list(selfId, orgIds, filterType, key, offset, size)
                .stream().map(CertificateService::view).toList());
    }

    CertificateView find(Access actor, String certificateNo) {
        Row row = mapper.find(certificateNo);
        if (row == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "证书不存在");
        if ("STUDENT".equals(actor.roleCode())) {
            if (row.studentId() != actor.userId()) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "只能查看本人证书");
            }
        } else if (!scope.ids(actor).contains(row.orgId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "该证书不在当前授权范围内");
        }
        return view(row);
    }

    private static CertificateView view(Row row) {
        return new CertificateView(row.certificateNo(), row.type(), row.studentName(), row.studentNo(),
                row.title(), row.hours(), row.issuedAt(), row.score(), row.revokedAt(),
                row.revokedAt() == null, "一体化教学平台");
    }
}