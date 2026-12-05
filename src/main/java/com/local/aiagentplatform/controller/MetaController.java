package com.local.aiagentplatform.controller;

import com.local.aiagentplatform.model.AppMeta;
import com.local.aiagentplatform.service.AppMetaService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/meta")
public class MetaController {

    private final AppMetaService appMetaService;

    public MetaController(AppMetaService appMetaService) {
        this.appMetaService = appMetaService;
    }

    @GetMapping
    public AppMeta getMeta() {
        return appMetaService.getMeta();
    }
}
