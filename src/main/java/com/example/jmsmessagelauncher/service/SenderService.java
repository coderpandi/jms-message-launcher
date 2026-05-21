package com.example.jmsmessagelauncher.service;

import com.example.jmsmessagelauncher.model.EnvironmentConfig;
import com.example.jmsmessagelauncher.model.HeaderProperty;
import com.example.jmsmessagelauncher.model.ResolvedEnvironmentConfig;
import com.example.jmsmessagelauncher.model.SendMessageRequest;
import com.example.jmsmessagelauncher.model.SendMessageResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import javax.jms.Connection;
import javax.jms.ConnectionFactory;
import javax.jms.Destination;
import javax.jms.JMSException;
import javax.jms.MessageProducer;
import javax.jms.Session;
import javax.jms.TextMessage;
import javax.naming.Context;
import javax.naming.InitialContext;
import javax.naming.NamingException;
import java.util.Hashtable;
import java.util.List;

@Service
public class SenderService {

    private static final Logger log = LoggerFactory.getLogger(SenderService.class);

    private final EnvironmentService environmentService;

    public SenderService(EnvironmentService environmentService) {
        this.environmentService = environmentService;
    }

    public SendMessageResponse send(SendMessageRequest request) {
        SendOperation sendOperation = validateAndResolve(request);

        Context context = null;
        Connection connection = null;
        Session session = null;
        MessageProducer producer = null;
        String stage = "creating JNDI context";

        try {
            context = createInitialContext(sendOperation);

            stage = "looking up JMS factory";
            ConnectionFactory connectionFactory = lookupConnectionFactory(context, sendOperation.jmsFactory());

            stage = "looking up destination";
            Destination destination = lookupDestination(context, sendOperation.queueJndiName());

            stage = "creating JMS connection";
            connection = connectionFactory.createConnection();

            stage = "creating JMS session";
            session = connection.createSession(false, Session.AUTO_ACKNOWLEDGE);

            stage = "creating message producer";
            producer = session.createProducer(destination);

            stage = "building text message";
            TextMessage message = session.createTextMessage(sendOperation.messageBody());
            applyCorrelationId(message, sendOperation.correlationId());
            applyHeaders(message, sendOperation.headers());

            stage = "starting connection";
            connection.start();

            stage = "sending message";
            producer.send(message);

            return new SendMessageResponse(
                    true,
                    buildSuccessMessage(sendOperation),
                    sendOperation.environmentName(),
                    sendOperation.messageName(),
                    sendOperation.queueJndiName(),
                    sendOperation.payloadFileName(),
                    sendOperation.correlationId()
            );
        } catch (NamingException | JMSException exception) {
            log.error(
                    "JMS send failed during {}. Environment='{}', message='{}', providerUrl='{}', jndiFactory='{}', jmsFactory='{}', queueJndiName='{}', payloadFileName='{}', correlationId='{}'.",
                    stage,
                    sendOperation.environmentName(),
                    sendOperation.messageName(),
                    sendOperation.providerUrl(),
                    sendOperation.jndiFactory(),
                    sendOperation.jmsFactory(),
                    sendOperation.queueJndiName(),
                    sendOperation.payloadFileName(),
                    sendOperation.correlationId(),
                    exception
            );
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    buildFailureMessage(sendOperation, stage, exception),
                    exception
            );
        } finally {
            closeQuietly(producer);
            closeQuietly(session);
            closeQuietly(connection);
            closeQuietly(context);
        }
    }

    private SendOperation validateAndResolve(SendMessageRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Send request is required.");
        }

        String environmentName = requireValue(request.environmentName(), "Environment");
        String messageName = requireValue(request.messageName(), "Message");

        EnvironmentConfig environment = environmentService.getEnvironment(environmentName);
        ResolvedEnvironmentConfig resolvedEnvironment = environmentService.getResolvedEnvironment(environmentName);

        String providerUrl = firstNonBlank(request.providerUrl(), resolvedEnvironment.providerUrl());
        String jndiFactory = firstNonBlank(request.jndiFactory(), resolvedEnvironment.jndiFactory());
        String jmsFactory = firstNonBlank(request.jmsFactory(), resolvedEnvironment.jmsFactory());
        String queueJndiName = requireValue(request.queueJndiName(), "Queue JNDI Name");
        String payloadFileName = normalizeOptional(request.payloadFileName());
        String correlationId = normalizeOptional(request.correlationId());
        String messageBody = request.messageBody() == null ? "" : request.messageBody();
        List<HeaderProperty> headers = normalizeHeaders(request.headers());

        if (providerUrl.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "PROVIDER_URL is required.");
        }
        if (jndiFactory.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "JNDI_FACTORY is required.");
        }
        if (jmsFactory.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "JMS_FACTORY is required.");
        }

        return new SendOperation(
                environmentName,
                messageName,
                providerUrl,
                jndiFactory,
                jmsFactory,
                queueJndiName,
                payloadFileName,
                correlationId,
                headers,
                messageBody,
                normalizeOptional(environment.username()),
                normalizeOptional(environment.password())
        );
    }

    private Context createInitialContext(SendOperation sendOperation) throws NamingException {
        Hashtable<String, String> properties = new Hashtable<>();
        properties.put(Context.INITIAL_CONTEXT_FACTORY, sendOperation.jndiFactory());
        properties.put(Context.PROVIDER_URL, sendOperation.providerUrl());

        if (!sendOperation.username().isBlank()) {
            properties.put(Context.SECURITY_PRINCIPAL, sendOperation.username());
        }
        if (!sendOperation.password().isBlank()) {
            properties.put(Context.SECURITY_CREDENTIALS, sendOperation.password());
        }

        return new InitialContext(properties);
    }

    private ConnectionFactory lookupConnectionFactory(Context context, String jmsFactory) throws NamingException {
        Object connectionFactory = context.lookup(jmsFactory);
        if (!(connectionFactory instanceof ConnectionFactory typedFactory)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "JMS factory \"" + jmsFactory + "\" is not a valid JMS ConnectionFactory."
            );
        }
        return typedFactory;
    }

    private Destination lookupDestination(Context context, String queueJndiName) throws NamingException {
        Object destination = context.lookup(queueJndiName);
        if (!(destination instanceof Destination typedDestination)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Queue JNDI Name \"" + queueJndiName + "\" is not a valid JMS destination."
            );
        }
        return typedDestination;
    }

    private void applyCorrelationId(TextMessage message, String correlationId) throws JMSException {
        if (!correlationId.isBlank()) {
            message.setJMSCorrelationID(correlationId);
        }
    }

    private void applyHeaders(TextMessage message, List<HeaderProperty> headers) throws JMSException {
        for (HeaderProperty header : headers) {
            message.setStringProperty(header.key(), header.value());
        }
    }

    private List<HeaderProperty> normalizeHeaders(List<HeaderProperty> headers) {
        if (headers == null) {
            return List.of();
        }

        return headers.stream()
                .filter(header -> header != null && (hasText(header.key()) || hasText(header.value())))
                .map(header -> {
                    String key = normalizeOptional(header.key());
                    String value = normalizeOptional(header.value());

                    if (key.isBlank()) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Each header must include a key.");
                    }

                    return new HeaderProperty(key, value);
                })
                .toList();
    }

    private String requireValue(String value, String fieldName) {
        if (!hasText(value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, fieldName + " is required.");
        }
        return value.trim();
    }

    private String normalizeOptional(String value) {
        return value == null ? "" : value.trim();
    }

    private String firstNonBlank(String primary, String fallback) {
        return hasText(primary) ? primary.trim() : normalizeOptional(fallback);
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private String buildSuccessMessage(SendOperation sendOperation) {
        StringBuilder message = new StringBuilder()
                .append("Message sent to \"")
                .append(sendOperation.queueJndiName())
                .append("\" using environment \"")
                .append(sendOperation.environmentName())
                .append("\".");

        if (!sendOperation.correlationId().isBlank()) {
            message.append(" Correlation ID: ").append(sendOperation.correlationId()).append(".");
        }

        return message.toString();
    }

    private String buildFailureMessage(SendOperation sendOperation, String stage, Exception exception) {
        StringBuilder message = new StringBuilder()
                .append("Unable to send message to \"")
                .append(sendOperation.queueJndiName())
                .append("\" using environment \"")
                .append(sendOperation.environmentName())
                .append("\" during ")
                .append(stage);

        String reason = extractReason(exception);
        if (!reason.isBlank()) {
            message.append(": ").append(reason);
        } else {
            message.append(".");
        }

        return message.toString();
    }

    private String extractReason(Exception exception) {
        if (exception instanceof JMSException jmsException && jmsException.getLinkedException() != null) {
            String linkedMessage = jmsException.getLinkedException().getMessage();
            if (hasText(linkedMessage)) {
                return linkedMessage.trim();
            }
        }

        Throwable current = exception;
        while (current != null) {
            if (hasText(current.getMessage())) {
                return current.getMessage().trim();
            }
            current = current.getCause();
        }

        return "";
    }

    private void closeQuietly(MessageProducer producer) {
        if (producer == null) {
            return;
        }

        try {
            producer.close();
        } catch (JMSException ignored) {
        }
    }

    private void closeQuietly(Session session) {
        if (session == null) {
            return;
        }

        try {
            session.close();
        } catch (JMSException ignored) {
        }
    }

    private void closeQuietly(Connection connection) {
        if (connection == null) {
            return;
        }

        try {
            connection.close();
        } catch (JMSException ignored) {
        }
    }

    private void closeQuietly(Context context) {
        if (context == null) {
            return;
        }

        try {
            context.close();
        } catch (NamingException ignored) {
        }
    }

    private record SendOperation(
            String environmentName,
            String messageName,
            String providerUrl,
            String jndiFactory,
            String jmsFactory,
            String queueJndiName,
            String payloadFileName,
            String correlationId,
            List<HeaderProperty> headers,
            String messageBody,
            String username,
            String password
    ) {
    }
}
