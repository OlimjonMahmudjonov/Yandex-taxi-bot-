package uzonlinecourseproject.projectfor;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.telegram.telegrambots.meta.TelegramBotsApi;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.updatesreceivers.DefaultBotSession;
import uzonlinecourseproject.projectfor.telegramBot.YandexBot;

import java.security.Timestamp;
import java.time.LocalDateTime;

@SpringBootApplication
public class UzYandexBotProjectApplication {

    public static void main(String[] args) {
        SpringApplication.run(UzYandexBotProjectApplication.class, args);

        LocalDateTime now = LocalDateTime.now();
        System.out.println(now);
    }

    @Bean
    public TelegramBotsApi telegramBotsApi(YandexBot yandexBot) throws TelegramApiException {
        TelegramBotsApi botsApi = new TelegramBotsApi(DefaultBotSession.class);
        botsApi.registerBot(yandexBot);
        return botsApi;
    }

}
