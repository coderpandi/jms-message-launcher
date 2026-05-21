package com.example.jmsmessagelauncher.controller;

import com.example.jmsmessagelauncher.model.SendMessageRequest;
import com.example.jmsmessagelauncher.model.SendMessageResponse;
import com.example.jmsmessagelauncher.service.SenderService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/send")
public class SenderController {

    private final SenderService senderService;

    public SenderController(SenderService senderService) {
        this.senderService = senderService;
    }

    @PostMapping
    public SendMessageResponse sendMessage(@RequestBody SendMessageRequest request) {
        return senderService.send(request);
    }
}
