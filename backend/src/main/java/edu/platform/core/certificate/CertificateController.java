package edu.platform.core.certificate;

import edu.platform.core.auth.Access;
import edu.platform.core.web.ApiResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/certificates")
class CertificateController {
    private final CertificateService service;

    CertificateController(CertificateService service) {
        this.service = service;
    }

    @GetMapping
    ApiResult<CertificateService.Page> list(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                            @RequestParam(defaultValue = "1") int page,
                                            @RequestParam(defaultValue = "10") int size,
                                            @RequestParam(defaultValue = "") String type,
                                            @RequestParam(defaultValue = "") String keyword) {
        return ApiResult.ok(service.page(actor, page, size, type, keyword));
    }

    @GetMapping("/{certificateNo}")
    ApiResult<CertificateService.CertificateView> detail(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                                         @PathVariable String certificateNo) {
        return ApiResult.ok(service.find(actor, certificateNo));
    }
}