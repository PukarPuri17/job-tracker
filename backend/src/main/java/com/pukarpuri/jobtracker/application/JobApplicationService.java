package com.pukarpuri.jobtracker.application;

import com.pukarpuri.jobtracker.match.MatchService;
import com.pukarpuri.jobtracker.match.ResumeRepository;
import com.pukarpuri.jobtracker.sponsor.SponsorLookup;
import com.pukarpuri.jobtracker.sponsor.SponsorService;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Service
@Transactional(readOnly = true)
public class JobApplicationService {

    // Newest first, so the list reads like a timeline of the job search.
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final JobApplicationRepository repository;
    private final SponsorService sponsors;
    private final MatchService matcher;
    private final ResumeRepository resumes;

    public JobApplicationService(JobApplicationRepository repository, SponsorService sponsors,
            MatchService matcher, ResumeRepository resumes) {
        this.repository = repository;
        this.sponsors = sponsors;
        this.matcher = matcher;
        this.resumes = resumes;
    }

    public List<ApplicationResponse> list(Long userId, ApplicationStatus status) {
        List<JobApplication> found = status == null
                ? repository.findByUserId(userId, NEWEST_FIRST)
                : repository.findByUserIdAndStatus(userId, status, NEWEST_FIRST);
        return toResponses(userId, found);
    }

    public List<ApplicationResponse> search(Long userId, String query) {
        return toResponses(userId, repository.search(userId, query.trim()));
    }

    public ApplicationResponse get(Long userId, Long id) {
        return toResponse(find(userId, id));
    }

    // Not one transaction: the embedding model runs first, so no database connection is held while it works.
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ApplicationResponse create(Long userId, ApplicationRequest request) {
        JobApplication application = new JobApplication(userId, request.company().trim(), request.role().trim(), request.status());
        apply(request, application, true);
        return toResponse(repository.save(application));
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ApplicationResponse update(Long userId, Long id, ApplicationRequest request) {
        JobApplication application = find(userId, id);
        boolean roleChanged = !application.getRole().equals(request.role().trim());
        application.setCompany(request.company().trim());
        application.setRole(request.role().trim());
        application.setStatus(request.status());
        apply(request, application, roleChanged);
        return toResponse(repository.saveAndFlush(application));
    }

    @Transactional
    public void delete(Long userId, Long id) {
        repository.delete(find(userId, id));
    }

    /** One batched sponsor lookup for the whole list, not one per row (an N+1 query pattern). */
    private List<ApplicationResponse> toResponses(Long userId, List<JobApplication> found) {
        Map<String, SponsorLookup> lookups = sponsors.lookupAll(found.stream().map(JobApplication::getCompany).toList());
        Optional<ResumeRepository.Resume> resume = resumes.find(userId);
        return found.stream()
                .map(a -> ApplicationResponse.from(a, lookups.get(a.getCompany()), match(resume, a)))
                .toList();
    }

    /** Every response carries the company's H-1B sponsorship summary. */
    private ApplicationResponse toResponse(JobApplication application) {
        return ApplicationResponse.from(application, sponsors.lookup(application.getCompany()),
                match(resumes.find(application.getUserId()), application));
    }

    private MatchService.Match match(Optional<ResumeRepository.Resume> resume, JobApplication a) {
        if (resume.isEmpty() || a.getDescriptionEmbedding() == null) return null;
        return matcher.match(resume.get().content(), resume.get().embedding(),
                a.getRole() + ". " + a.getDescription(), a.getDescriptionEmbedding());
    }

    /** Someone else's application gives the same 404 as a missing one, so ids of other users' data are not revealed. */
    private JobApplication find(Long userId, Long id) {
        return repository.findByIdAndUserId(id, userId).orElseThrow(() -> new ApplicationNotFoundException(id));
    }

    /** roleChanged: the embedding covers role + description, so a new role needs a new embedding too. */
    private void apply(ApplicationRequest request, JobApplication application, boolean roleChanged) {
        application.setLocation(blankToNull(request.location()));
        application.setJobUrl(blankToNull(request.jobUrl()));
        application.setAppliedDate(request.appliedDate());
        application.setNotes(blankToNull(request.notes()));
        String description = blankToNull(request.description());
        if (roleChanged || !Objects.equals(description, application.getDescription())) {   // embed only on change
            application.setDescription(description, description == null ? null
                    : matcher.embed(application.getRole() + ". " + description));
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
