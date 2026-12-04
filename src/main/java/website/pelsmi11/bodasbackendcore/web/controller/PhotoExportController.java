package website.pelsmi11.bodasbackendcore.web.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import website.pelsmi11.bodasbackendcore.domain.service.admin.PhotoExportService;

import java.io.IOException;
import java.util.List;

/** Public route: the single-use ticket is the credential. */
@RestController
@RequestMapping("/api/v1/exports")
@Tag(name = "Admin Events")
public class PhotoExportController {

    private final PhotoExportService photoExportService;

    public PhotoExportController(PhotoExportService photoExportService) {
        this.photoExportService = photoExportService;
    }

    // Written on the request thread: an async body would be cut off by the async timeout.
    @GetMapping("/{ticket}")
    public void download(@PathVariable String ticket, HttpServletResponse response) throws IOException {
        List<String> s3Keys = photoExportService.redeem(ticket);
        response.setContentType("application/zip");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"fotos.zip\"");
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        photoExportService.writeZip(s3Keys, response.getOutputStream());
    }
}
