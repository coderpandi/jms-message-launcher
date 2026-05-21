package com.example.jmsmessagelauncher.service;

import com.example.jmsmessagelauncher.model.DefaultsConfig;
import com.example.jmsmessagelauncher.model.HeaderProperty;
import com.example.jmsmessagelauncher.model.MessageConfig;
import com.example.jmsmessagelauncher.model.PlaceholderResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

@Service
public class MockDataService {

    private final DefaultsService defaultsService;
    private final java.util.Map<String, MessageConfig> messages = new java.util.LinkedHashMap<>();

    public MockDataService(DefaultsService defaultsService) {
        this.defaultsService = defaultsService;
        messages.put("Create Order", new MessageConfig(
                "Create Order",
                "jms/queue/CreateOrder",
                "CreateOrder.xml",
                List.of(
                        new HeaderProperty("eventType", "CREATE_ORDER"),
                        new HeaderProperty("sourceSystem", "OMS")
                ),
                """
                <CreateOrderRequest>
                  <orderNumber>100200300</orderNumber>
                  <customerId>CUST-1001</customerId>
                  <status>NEW</status>
                </CreateOrderRequest>
                """
        ));
        messages.put("Cancel Order", new MessageConfig(
                "Cancel Order",
                "jms/queue/CancelOrder",
                "CancelOrder.xml",
                List.of(
                        new HeaderProperty("eventType", "CANCEL_ORDER"),
                        new HeaderProperty("reasonCode", "CUSTOMER_REQUEST")
                ),
                """
                <CancelOrderRequest>
                  <orderNumber>100200300</orderNumber>
                  <cancelReason>Customer requested cancellation.</cancelReason>
                </CancelOrderRequest>
                """
        ));
        messages.put("Update Order", new MessageConfig(
                "Update Order",
                "jms/queue/UpdateOrder",
                "UpdateOrder.xml",
                List.of(
                        new HeaderProperty("eventType", "UPDATE_ORDER"),
                        new HeaderProperty("priority", "NORMAL")
                ),
                """
                <UpdateOrderRequest>
                  <orderNumber>100200300</orderNumber>
                  <shipmentMethod>GROUND</shipmentMethod>
                  <note>Address verification completed.</note>
                </UpdateOrderRequest>
                """
        ));
    }

    public DefaultsConfig getDefaults() {
        return defaultsService.getDefaults();
    }

    public List<MessageConfig> getMessages() {
        return new ArrayList<>(messages.values());
    }

    public MessageConfig getMessage(String name) {
        MessageConfig message = messages.get(name);
        if (message == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Message not found: " + name);
        }
        return message;
    }

    public PlaceholderResponse placeholderResponse() {
        return new PlaceholderResponse(true, "Not implemented yet - placeholder only");
    }
}
