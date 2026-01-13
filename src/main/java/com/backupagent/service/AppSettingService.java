package com.backupagent.service;

import com.backupagent.domain.AppSettingEntity;
import com.backupagent.repository.AppSettingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class AppSettingService {

    private final AppSettingRepository repo;

    public AppSettingService(AppSettingRepository repo) {
        this.repo = repo;
    }

    public Optional<String> get(String key) {
        return repo.findById(key).map(AppSettingEntity::getValue);
    }

    @Transactional
    public void put(String key, String value) {
        AppSettingEntity e = new AppSettingEntity();
        e.setKey(key);
        e.setValue(value);
        repo.save(e);
    }
}
