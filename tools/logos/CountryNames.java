import java.util.Locale;
import java.util.TreeSet;

/** Writes each country's code, its three-letter code and its names: in the languages playlists are written in, and in its own. */
public class CountryNames {
    public static void main(String[] args) {
        for (String country : Locale.getISOCountries()) {
            Locale place = Locale.of("", country);
            TreeSet<String> names = new TreeSet<>();
            for (String language : "en ar fr de es tr it pt nl ru pl".split(" ")) names.add(place.getDisplayCountry(Locale.of(language)));
            for (Locale own : Locale.getAvailableLocales()) if (own.getCountry().equals(country)) names.add(place.getDisplayCountry(own));
            System.out.println(country.toLowerCase(Locale.ROOT) + "\t" + place.getISO3Country().toLowerCase(Locale.ROOT) + "\t" + String.join("\t", names));
        }
    }
}
