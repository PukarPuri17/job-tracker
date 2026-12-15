package com.pukarpuri.jobtracker.application;

import com.pukarpuri.jobtracker.user.AppUserPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/applications")
public class JobApplicationController {

    private final JobApplicationService service;

    public JobApplicationController(JobApplicationService service) {
        this.service = service;
    }

    @GetMapping
    public List<ApplicationResponse> list(@AuthenticationPrincipal AppUserPrincipal user,
            @RequestParam(required = false) ApplicationStatus status) {
        return service.list(user.id(), status);
    }

    /** GET /api/applications/search?q=data analyst -intern */
    @GetMapping("/search")
    public List<ApplicationResponse> search(@AuthenticationPrincipal AppUserPrincipal user, @RequestParam String q) {
        if (q.isBlank() || q.length() > 200) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "q must be 1 to 200 characters");
        }
        return service.search(user.id(), q);
    }

    @GetMapping("/{id}")
    public ApplicationResponse get(@AuthenticationPrincipal AppUserPrincipal user, @PathVariable Long id) {
        return service.get(user.id(), id);
    }

    @PostMapping
    public ResponseEntity<ApplicationResponse> create(@AuthenticationPrincipal AppUserPrincipal user,
            @Valid @RequestBody ApplicationRequest request) {
        ApplicationResponse created = service.create(user.id(), request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    public ApplicationResponse update(@AuthenticationPrincipal AppUserPrincipal user, @PathVariable Long id,
            @Valid @RequestBody ApplicationRequest request) {
        return service.update(user.id(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AppUserPrincipal user, @PathVariable Long id) {
        service.delete(user.id(), id);
    }
}
