package com.enterprise.llm.ingestion.api;

import com.enterprise.llm.common.exception.ResourceNotFoundException;
import com.enterprise.llm.ingestion.model.Document;
import com.enterprise.llm.ingestion.model.IngestionResponse;
import com.enterprise.llm.ingestion.repository.DocumentRepository;
import com.enterprise.llm.ingestion.service.DocumentIngestionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/ingest")
@Tag(name = "Ingestion", description = "Document upload, status, listing, and deletion")
public class IngestionController {
    private static final Logger logger = LoggerFactory.getLogger(IngestionController.class);
    private static final Set<String> ALLOWED_EXTENSIONS =
            Set.of("pdf", "docx", "txt", "md", "html", "csv");
    private static final int MAX_PAGE_SIZE = 100;

    private final DocumentRepository       documentRepository;
    private final DocumentIngestionService ingestionService;

    public IngestionController(
            DocumentRepository documentRepository,
            DocumentIngestionService ingestionService
    ) {
        this.documentRepository = documentRepository;
        this.ingestionService   = ingestionService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload a document for asynchronous ingestion")
    public ResponseEntity<IngestionResponse> ingest(
            @RequestParam("file") MultipartFile file,
            @RequestHeader(value = "X-User-ID", defaultValue = "anonymous") String userId
    ) throws Exception {
        if (file.isEmpty()) {
            return ResponseEntity.badRequest().build();
        }
        String extension = getExtension(file.getOriginalFilename());
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            return ResponseEntity.badRequest().build();
        }

        // Persist document record — status starts as PROCESSING
        Document doc = documentRepository.save(
                new Document(file.getOriginalFilename(), file.getContentType(),
                        file.getSize(), userId));

        logger.info("Document accepted: documentId={}, filename={}, uploadedBy={}",
                doc.getId(), doc.getFilename(), userId);

        // Trigger async ingestion (returns immediately)
        ingestionService.ingest(doc.getId(), file.getBytes());

        return ResponseEntity.accepted().body(IngestionResponse.accepted(doc.getId(), doc.getFilename()));
    }

    @GetMapping("/{documentId}")
    @Operation(summary = "Get the ingestion status of a single document")
    public ResponseEntity<IngestionResponse> status(@PathVariable UUID documentId) {
        Document doc = documentRepository.findById(documentId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found: " + documentId));
        return ResponseEntity.ok(new IngestionResponse(
                doc.getId(), doc.getFilename(), doc.getStatus().name(), doc.getErrorMessage()));
    }

    @GetMapping
    @Operation(summary = "List the caller's own documents, most recently uploaded first")
    public ResponseEntity<Page<IngestionResponse>> list(
            @RequestHeader(value = "X-User-ID", defaultValue = "anonymous") String userId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        int boundedSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        PageRequest pageRequest = PageRequest.of(Math.max(page, 0), boundedSize, Sort.by(Sort.Direction.DESC, "createdAt"));

        Page<IngestionResponse> results = documentRepository.findByUploadedBy(userId, pageRequest)
                .map(doc -> new IngestionResponse(doc.getId(), doc.getFilename(), doc.getStatus().name(), doc.getErrorMessage()));

        return ResponseEntity.ok(results);
    }

    @DeleteMapping("/{documentId}")
    @Operation(summary = "Delete a document and its indexed chunks (owner only)")
    public ResponseEntity<Void> delete(
            @PathVariable UUID documentId,
            @RequestHeader(value = "X-User-ID", defaultValue = "anonymous") String userId
    ) {
        Document doc = documentRepository.findById(documentId)
                // Don't reveal existence of documents the caller doesn't own.
                .filter(d -> d.getUploadedBy().equals(userId))
                .orElseThrow(() -> new ResourceNotFoundException("Document not found: " + documentId));

        ingestionService.deleteDocument(doc.getId());
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }

    private String getExtension(String filename) {
        if (filename == null || !filename.contains(".")) return "";
        return filename.substring(filename.lastIndexOf('.') + 1).toLowerCase();
    }
}
