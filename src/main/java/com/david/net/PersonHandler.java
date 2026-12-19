package com.david.net;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class PersonHandler implements HttpHandler {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private final Map<UUID, Person> personMap = new ConcurrentHashMap<>();

    public record Person(UUID id, String name, int age) {
    }

    public record NewPersonDto(String name, int age) {
    }

    @Override
    public void handle(HttpExchange t) throws IOException {
        t.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        String path = t.getRequestURI().getPath();
        String basePath = t.getHttpContext().getPath();
        String suffix = path.substring(basePath.length());
        UUID id = null;
        if (!suffix.isEmpty() && !suffix.equals("/")) {
            if (!suffix.startsWith("/") || suffix.substring(1).contains("/")) {
                send(t, 404, Map.of("error", "Resource not found"));
                return;
            }
            try {
                id = UUID.fromString(suffix.substring(1));
            } catch (IllegalArgumentException e) {
                send(t, 400, Map.of("error", "Invalid identifier"));
                return;
            }
        }

        switch (t.getRequestMethod()) {
            case "GET" -> {
                if (id == null) {
                    send(t, 200, personMap.values());
                } else {
                    Person person = personMap.get(id);
                    if (person == null) {
                        send(t, 404, Map.of("error", "Person not found"));
                    } else {
                        send(t, 200, person);
                    }
                }
            }
            case "POST", "PUT" -> {
                boolean create = t.getRequestMethod().equals("POST");
                if (create == (id != null)) {
                    send(t, 400, Map.of("error", "Invalid route for method"));
                    return;
                }
                NewPersonDto dto;
                try {
                    dto = MAPPER.readValue(t.getRequestBody(), NewPersonDto.class);
                } catch (JsonProcessingException e) {
                    send(t, 400, Map.of("error", "Invalid JSON"));
                    return;
                }
                if (dto == null || dto.name() == null || dto.name().isBlank() || dto.age() < 0) {
                    send(t, 400, Map.of("error", "Invalid person data"));
                    return;
                }
                Person person = new Person(create ? UUID.randomUUID() : id, dto.name(), dto.age());
                if (create) {
                    personMap.put(person.id(), person);
                } else if (personMap.replace(id, person) == null) {
                    send(t, 404, Map.of("error", "Person not found"));
                    return;
                }
                send(t, 200, person);
            }
            case "DELETE" -> {
                if (id == null) {
                    send(t, 400, Map.of("error", "Missing identifier"));
                } else if (personMap.remove(id) == null) {
                    send(t, 404, Map.of("error", "Person not found"));
                } else {
                    t.sendResponseHeaders(204, -1);
                    t.close();
                }
            }
            default -> {
                t.getResponseHeaders().set("Allow", "GET, POST, PUT, DELETE");
                send(t, 405, Map.of("error", "Method not allowed"));
            }
        }
    }

    private void send(HttpExchange exchange, int status, Object body) throws IOException {
        byte[] response = MAPPER.writeValueAsBytes(body);
        exchange.sendResponseHeaders(status, response.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(response);
        }
    }
}
