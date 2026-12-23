package com.pgmangement1.pg_manager;

import java.util.TimeZone;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class PgManagerApplication {

	/** The PG works in Indian time: "today", due dates and the 02:00 backup must not depend on the phone's JVM setting. */
	public static final String APP_TIME_ZONE = "Asia/Kolkata";

	public static void main(String[] args) {
		useAppTimeZone(); // must run before Spring starts, so every date and scheduled job sees the same zone
		SpringApplication.run(PgManagerApplication.class, args);
	}

	public static void useAppTimeZone() {
		TimeZone.setDefault(TimeZone.getTimeZone(APP_TIME_ZONE));
	}

}