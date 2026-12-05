package fr.cytech.philo.philosopher.token;

import fr.cytech.philo.philosopher.PhilosopherProperties;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "philosopher.mode", havingValue = "token")
public class TokenConfig {

    @Bean
    public TokenState tokenState(PhilosopherProperties props) {
        int i = props.index();
        int n = props.total();
        // règle de test : ma fourchette + celle à +2 (modulo n)
        Set<Integer> needed = Set.of(i, (i + 2) % n);
        // au départ, chacun détient uniquement SA fourchette
        return new TokenState(props.id(), needed, Set.of(i));
    }
}