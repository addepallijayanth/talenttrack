package com.talenttrack.config;

import com.talenttrack.candidate.CandidateRepository;
import com.talenttrack.candidate.CandidateService;
import com.talenttrack.candidate.CandidateStatus;
import com.talenttrack.candidate.dto.CandidateRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/** Adds sample candidates to an empty database so the app can be tried at once. Off in tests. */
@Component
@ConditionalOnProperty(name = "app.demo-data.enabled", havingValue = "true")
class DemoDataLoader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataLoader.class);

    private final CandidateRepository repository;
    private final CandidateService service;

    DemoDataLoader(CandidateRepository repository, CandidateService service) {
        this.repository = repository;
        this.service = service;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (repository.count() > 0) {
            return;
        }
        List<CandidateRequest> samples = List.of(
                sample("Asha", "Rao", "asha.rao@example.com", "Bengaluru", "Senior Java Developer", "Acme Corp", 7,
                        CandidateStatus.INTERVIEWING, Set.of("java", "spring boot", "postgresql", "kafka")),
                sample("Rahul", "Verma", "rahul.verma@example.com", "Hyderabad", "Backend Engineer", "Globex", 4,
                        CandidateStatus.SCREENING, Set.of("java", "spring boot", "aws")),
                sample("Priya", "Nair", "priya.nair@example.com", "Chennai", "Full Stack Developer", "Initech", 3,
                        CandidateStatus.NEW, Set.of("javascript", "react", "node.js", "java")),
                sample("Daniel", "Smith", "daniel.smith@example.com", "London", "Engineering Manager", "Umbrella", 12,
                        CandidateStatus.OFFERED, Set.of("leadership", "java", "microservices")),
                sample("Meera", "Iyer", "meera.iyer@example.com", "Pune", "Data Engineer", "Stark Industries", 5,
                        CandidateStatus.NEW, Set.of("python", "spark", "sql")),
                sample("Karan", "Mehta", "karan.mehta@example.com", "Bengaluru", "DevOps Engineer", "Wayne Enterprises", 6,
                        CandidateStatus.HIRED, Set.of("kubernetes", "docker", "aws", "terraform")),
                sample("Sara", "Khan", "sara.khan@example.com", "Mumbai", "QA Automation Engineer", "Hooli", 2,
                        CandidateStatus.REJECTED, Set.of("selenium", "java", "testing")),
                sample("Vikram", "Singh", "vikram.singh@example.com", "Delhi", "Junior Developer", "Pied Piper", 1,
                        CandidateStatus.NEW, Set.of("java", "sql")));
        samples.forEach(service::create);
        log.info("Loaded {} demo candidates", samples.size());
    }

    private static CandidateRequest sample(String first, String last, String email, String location, String title,
                                           String company, int years, CandidateStatus status, Set<String> skills) {
        return new CandidateRequest(first, last, email, null, location, title, company, years, status, skills, null);
    }
}
