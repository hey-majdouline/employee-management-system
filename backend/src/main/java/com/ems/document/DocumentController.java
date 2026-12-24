package com.ems.document;

import com.ems.common.PageResponse;
import com.ems.document.DocumentDtos.CreateDocumentRequest;
import com.ems.document.DocumentDtos.DocumentDecisionRequest;
import com.ems.document.DocumentDtos.DocumentRequestResponse;
import com.ems.document.DocumentDtos.DocumentTypeResponse;
import com.ems.document.entity.DocumentStatus;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class DocumentController {

    private final DocumentService documentService;

    public DocumentController(DocumentService documentService) {
        this.documentService = documentService;
    }

    @GetMapping("/document-types")
    public List<DocumentTypeResponse> listTypes() {
        return documentService.listTypes();
    }

    @PostMapping("/document-requests")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_document:request')")
    public DocumentRequestResponse submit(@Valid @RequestBody CreateDocumentRequest request) {
        return documentService.submit(request);
    }

    @GetMapping("/document-requests/me")
    @PreAuthorize("hasAuthority('PERM_document:read:self')")
    public PageResponse<DocumentRequestResponse> myRequests(@RequestParam(defaultValue = "0") int page,
                                                            @RequestParam(defaultValue = "20") int size) {
        return documentService.listMine(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
    }

    @GetMapping("/document-requests")
    @PreAuthorize("hasAuthority('PERM_document:read:all')")
    public PageResponse<DocumentRequestResponse> allRequests(@RequestParam(required = false) DocumentStatus status,
                                                             @RequestParam(defaultValue = "0") int page,
                                                             @RequestParam(defaultValue = "20") int size) {
        return documentService.listAll(status, Math.max(page, 0), Math.min(Math.max(size, 1), 100));
    }

    @GetMapping("/document-requests/{id}")
    @PreAuthorize("hasAnyAuthority('PERM_document:read:all', 'PERM_document:read:self')")
    public DocumentRequestResponse get(@PathVariable Long id) {
        return documentService.get(id);
    }

    @PostMapping("/document-requests/{id}/cancel")
    @PreAuthorize("hasAuthority('PERM_document:read:self')")
    public DocumentRequestResponse cancel(@PathVariable Long id) {
        return documentService.cancel(id);
    }

    @PostMapping("/document-requests/{id}/approve")
    @PreAuthorize("hasAuthority('PERM_document:process')")
    public DocumentRequestResponse approve(@PathVariable Long id, @Valid @RequestBody(required = false) DocumentDecisionRequest request) {
        return documentService.approve(id, request == null ? null : request.comment());
    }

    @PostMapping("/document-requests/{id}/reject")
    @PreAuthorize("hasAuthority('PERM_document:process')")
    public DocumentRequestResponse reject(@PathVariable Long id, @Valid @RequestBody(required = false) DocumentDecisionRequest request) {
        return documentService.reject(id, request == null ? null : request.comment());
    }

    @GetMapping("/documents/{id}/download")
    @PreAuthorize("hasAnyAuthority('PERM_document:download:self', 'PERM_document:read:all')")
    public ResponseEntity<byte[]> download(@PathVariable Long id) {
        DocumentService.DownloadFile file = documentService.download(id);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(file.mimeType()));
        headers.setContentDisposition(ContentDisposition.attachment().filename(file.fileName(), StandardCharsets.UTF_8).build());
        headers.setContentLength(file.content().length);
        return new ResponseEntity<>(file.content(), headers, HttpStatus.OK);
    }
}
