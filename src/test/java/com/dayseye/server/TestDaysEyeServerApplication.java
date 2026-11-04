package com.dayseye.server;

import org.springframework.boot.SpringApplication;

public class TestDaysEyeServerApplication {

	public static void main(String[] args) {
		SpringApplication.from(DaysEyeServerApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
