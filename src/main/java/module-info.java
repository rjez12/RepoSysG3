module com.desarrollo.reposys {
    requires javafx.controls;
    requires javafx.fxml;

    requires java.sql;
    requires java.naming;
    requires java.net.http;
    requires jakarta.persistence;
    requires org.hibernate.orm.core;
    requires org.postgresql.jdbc;
    requires flyway.core; // Flyway no declara nombre de módulo: se deriva del JAR
    requires com.fasterxml.jackson.databind;
    requires java.logging;
    requires java.desktop;
    requires net.sf.jasperreports.core;
    requires net.sf.jasperreports.pdf;
    requires com.fasterxml.jackson.datatype.jsr310;

    // Hibernate necesita reflexión sobre las entidades
    opens com.desarrollo.reposys.model to org.hibernate.orm.core, javafx.base;
    // FXML necesita reflexión sobre los controladores
    opens com.desarrollo.reposys.controller to javafx.fxml;
    opens com.desarrollo.reposys to javafx.fxml;
    // Jackson convierte el JSON de Supabase en records de este paquete
    opens com.desarrollo.reposys.api to com.fasterxml.jackson.databind;

    exports com.desarrollo.reposys;
    exports com.desarrollo.reposys.controller;
    exports com.desarrollo.reposys.model;
    exports com.desarrollo.reposys.service;
    exports com.desarrollo.reposys.api;
}
