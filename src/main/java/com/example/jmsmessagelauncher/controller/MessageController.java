package com.example.jmsmessagelauncher.controller;

import com.example.jmsmessagelauncher.model.MessageConfig;
import com.example.jmsmessagelauncher.model.PlaceholderResponse;
import com.example.jmsmessagelauncher.service.MessageService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/messages")
public class MessageController {

    private final MessageService messageService;

    public MessageController(MessageService messageService) {
        this.messageService = messageService;
    }

    @GetMapping
    public List<MessageConfig> getMessages() {
        return messageService.getMessages();
    }

    @GetMapping("/{name}")
    public MessageConfig getMessage(@PathVariable String name) {
        return messageService.getMessage(name);
    }

    @PostMapping
    public PlaceholderResponse createMessage(@RequestBody MessageConfig messageConfig) {
        MessageConfig savedMessage = messageService.createMessage(messageConfig);
        return new PlaceholderResponse(true, "Message \"" + savedMessage.name() + "\" added successfully.");
    }

    @PutMapping("/{name}")
    public PlaceholderResponse updateMessage(@PathVariable String name, @RequestBody MessageConfig messageConfig) {
        MessageConfig savedMessage = messageService.updateMessage(name, messageConfig);
        return new PlaceholderResponse(true, "Message \"" + savedMessage.name() + "\" saved successfully.");
    }

    @DeleteMapping("/{name}")
    public PlaceholderResponse deleteMessage(@PathVariable String name) {
        messageService.deleteMessage(name);
        return new PlaceholderResponse(true, "Message \"" + name + "\" deleted successfully.");
    }
}
