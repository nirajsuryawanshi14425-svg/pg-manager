package com.pgmangement1.pg_manager.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component("app")
public class AppInfo {
    private final String name;
    private final String address;
    private final String phone;

    public AppInfo(@Value("${app.pg-name:Mahalaxmi Boys PG}") String name,
                   @Value("${app.pg-address:}") String address,
                   @Value("${app.pg-phone:}") String phone) {
        this.name = name;
        this.address = address;
        this.phone = phone;
    }

    public String getName() {
        return name;
    }

    public String getAddress() {
        return address;
    }

    public String getPhone() {
        return phone;
    }
}
