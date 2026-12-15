package com.pukarpuri.jobtracker.match;

import com.pukarpuri.jobtracker.user.AppUserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

/** The signed-in user's resume, pasted as text. Saving it embeds it, so every application gets a match. */
@RestController
@RequestMapping("/api/resume")
public class ResumeController {

    public record ResumeRequest(@NotBlank @Size(max = 20000) String content) {
    }

    public record ResumeResponse(String content, LocalDateTime updatedAt) {
    }

    private final ResumeRepository resumes;
    private final MatchService matcher;

    public ResumeController(ResumeRepository resumes, MatchService matcher) {
        this.resumes = resumes;
        this.matcher = matcher;
    }

    /** 204 when the user has not saved a resume yet. */
    @GetMapping
    public ResponseEntity<ResumeResponse> get(@AuthenticationPrincipal AppUserPrincipal user) {
        return resumes.find(user.id())
                .map(r -> ResponseEntity.ok(new ResumeResponse(r.content(), r.updatedAt())))
                .orElse(ResponseEntity.noContent().build());
    }

    @PutMapping
    public ResumeResponse save(@AuthenticationPrincipal AppUserPrincipal user, @Valid @RequestBody ResumeRequest request) {
        String content = request.content().strip();
        LocalDateTime now = LocalDateTime.now();
        resumes.save(user.id(), content, matcher.embed(content), now);   // embedded before the write, outside any transaction
        return new ResumeResponse(content, now);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AppUserPrincipal user) {
        resumes.delete(user.id());
    }
}
