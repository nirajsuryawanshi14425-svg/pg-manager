package com.pgmangement1.pg_manager.config;

import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.repository.PgRepository;
import com.pgmangement1.pg_manager.service.RentRuleService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** On start: makes sure a first PG exists, and that every PG has its starting rent rule. */
@Component
public class DataInitializer implements ApplicationRunner {

    private final PgRepository pgRepository;
    private final AppInfo appInfo;
    private final RentRuleService rentRuleService;

    public DataInitializer(PgRepository pgRepository, AppInfo appInfo, RentRuleService rentRuleService) {
        this.pgRepository = pgRepository;
        this.appInfo = appInfo;
        this.rentRuleService = rentRuleService;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (pgRepository.count() == 0) {
            Pg pg = new Pg();
            pg.setName(appInfo.getName());
            pg.setAddress(blankToNull(appInfo.getAddress()));
            pg.setPhone(blankToNull(appInfo.getPhone()));
            pgRepository.save(pg);
        }
        for (Pg pg : pgRepository.findAll()) {
            rentRuleService.ensureBaseRule(pg);
        }
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}