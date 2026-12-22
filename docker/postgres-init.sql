-- База на каждый сервис (database per service): сервис уведомлений не видит таблиц CRM, и наоборот.
CREATE DATABASE notifications OWNER crm;
CREATE DATABASE chats OWNER crm;
CREATE DATABASE integration OWNER crm;
