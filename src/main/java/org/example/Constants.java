package org.example;

public final class Constants {

    public static final String CONFIG_PATH_PROPERTY = "hikingapp.config";//путь к внешнему файлу настроек
    public static final String DEFAULT_CONFIG_RESOURCE = "environment.properties";//имя встроенного файла по умолчанию
    public static final String DATA_DIRECTORY_KEY = "data.dir";// ключ по которому получим имя каталога из файла
    public static final String EQUIPMENT_CATEGORIES_KEY = "equipment.categories";// ключ настройки со списком категорий снаряжения
    public static final String ROUTE_DIFFICULTY_PREFIX = "route.difficulty"; // ключи уровней сложности

    public static final String DEFAULT_YAML_RESOURCE = "environment.yml";// YAML-файл который открываем по умолчанию
    public static final String DEFAULT_XML_RESOURCE = "environment.xml";// XML-файл который открываем по умолчанию

    public static final String DEFAULT_HISTORY_ACTOR = "system"; // имя исполнителя для операций выполненных системой

    public static final String DATABASE_CONFIG_PATH_PROPERTY = "hikingapp.database.config";//путь к внешнему файлу настроек базы данных

    public static final String DEFAULT_DATABASE_CONFIG_RESOURCE = "database.properties";//имя встроенного файла настроек базы данных
    public static final String MONGO_URI_ENV = "HIKINGAPP_MONGO_URI";
    public static final String DEFAULT_MONGO_URI = "mongodb://127.0.0.1:27017/?serverSelectionTimeoutMS=3000";

    private Constants() {
    }
}
