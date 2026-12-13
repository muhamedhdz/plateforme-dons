package fr.uca.dons.service;

import fr.uca.dons.depot.AnnonceRepository;
import fr.uca.dons.depot.LotRepository;
import fr.uca.dons.domaine.Annonce;
import fr.uca.dons.domaine.Lot;
import fr.uca.dons.domaine.StatutAnnonce;
import fr.uca.dons.domaine.StatutLot;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ServiceLot {
    private final LotRepository lots;
    private final AnnonceRepository annonces;
    private final Clock horloge;

    public ServiceLot(LotRepository lots, AnnonceRepository annonces, Clock horloge) {
        this.lots = lots;
        this.annonces = annonces;
        this.horloge = horloge;
    }

    public record Saisie(String titre, String description, List<Long> annonceIds, StatutLot statut) {}

    @Transactional(readOnly = true)
    public List<LotVue> lister() {
        var liste = lots.findAll(Sort.by("id"));
        var parLot = annonces.findByLotIsNotNullOrderById().stream()
                .collect(Collectors.groupingBy(a -> a.getLot().getId()));
        return liste.stream().map(lot -> vue(lot, parLot.getOrDefault(lot.getId(), List.of()))).toList();
    }

    @Transactional(readOnly = true)
    public LotVue consulter(Long id) {
        return vue(lots.findById(id).orElseThrow(ServiceLot::introuvable));
    }

    private LotVue vue(Lot lot) {
        return vue(lot, annonces.findByLotIdOrderById(lot.getId()));
    }

    private static LotVue vue(Lot lot, List<Annonce> membres) {
        return LotVue.depuis(lot, membres.stream().map(AnnonceVue::depuis).toList());
    }

    public LotVue creer(Long donneurId, Saisie saisie) {
        Lot lot = new Lot();
        renseigner(lot, saisie, false);
        var ids = composition(saisie.annonceIds());
        var membres = annonces.verrouillerComposition(null, ids);
        verifier(membres, ids, donneurId, null);
        lot.setDateCreation(lot.getDateModification());
        lot.setStatut(StatutLot.DISPONIBLE);
        lot.setDonneur(membres.getFirst().getDonneur());
        lots.save(lot);
        membres.forEach(a -> rattacher(a, lot, lot.getDateModification()));
        lots.flush();
        return vue(lot, membres);
    }

    public LotVue modifier(Long id, Long donneurId, Saisie saisie, Predicate<LotVue> condition) {
        Lot lot = pourEcriture(id, donneurId);
        var demandes = saisie.annonceIds();
        var verrouillees = annonces.verrouillerComposition(id, demandes == null ? List.of() : demandes);
        var actuelles = verrouillees.stream().filter(a -> lot.equals(a.getLot())).toList();
        verifierCondition(lot, actuelles, condition);
        if (lot.getStatut() == StatutLot.DONNE) {
            throw new ConflitMetierException("Le lot est déjà donné.");
        }
        renseigner(lot, saisie, true);
        var membres = actuelles;
        if (demandes != null) {
            var ids = composition(demandes);
            membres = verrouillees.stream().filter(a -> ids.contains(a.getId())).toList();
            verifier(membres, ids, donneurId, lot);
            actuelles.stream().filter(a -> !ids.contains(a.getId()))
                    .forEach(a -> rattacher(a, null, lot.getDateModification()));
            membres.stream().filter(a -> a.getLot() == null)
                    .forEach(a -> rattacher(a, lot, lot.getDateModification()));
        }
        if (saisie.statut() != null) {
            lot.setStatut(saisie.statut());
        }
        if (lot.getStatut() == StatutLot.DONNE) {
            for (Annonce annonce : membres) {
                annonce.setStatut(StatutAnnonce.DONNEE);
                annonce.setDateModification(lot.getDateModification());
            }
        }
        lots.flush();
        return vue(lot, membres);
    }

    public void supprimer(Long id, Long donneurId, Predicate<LotVue> condition) {
        var lot = pourEcriture(id, donneurId);
        var membres = annonces.verrouillerComposition(id, List.of());
        verifierCondition(lot, membres, condition);
        Instant date = horloge.instant();
        membres.forEach(a -> rattacher(a, null, date));
        lots.delete(lot);
    }

    private Lot pourEcriture(Long id, Long donneurId) {
        var lot = lots.findPourModificationById(id).orElseThrow(ServiceLot::introuvable);
        if (!lot.getDonneur().getId().equals(donneurId)) {
            throw new AccesInterditException("Seul le donneur peut modifier ou supprimer ce lot.");
        }
        return lot;
    }

    private static void verifierCondition(Lot lot, List<Annonce> membres, Predicate<LotVue> condition) {
        if (!condition.test(vue(lot, membres))) {
            throw new PreconditionEchoueeException("La version du lot a changé.");
        }
    }

    private static RessourceIntrouvableException introuvable() {
        return new RessourceIntrouvableException("Lot introuvable.");
    }

    private void renseigner(Lot lot, Saisie saisie, boolean partielle) {
        if (!partielle || saisie.titre() != null) {
            lot.setTitre(ServiceAnnonce.texteRequis(saisie.titre(), "Le titre", 255));
        }
        if (!partielle || saisie.description() != null) {
            lot.setDescription(ServiceAnnonce.texteRequis(saisie.description(), "La description", Integer.MAX_VALUE));
        }
        lot.setDateModification(horloge.instant().truncatedTo(ChronoUnit.MICROS));
    }

    private static Set<Long> composition(List<Long> demandes) {
        var ids = demandes == null ? Set.<Long>of() : new HashSet<>(demandes);
        if (ids.size() < 2 || ids.contains(null)) {
            throw new RequeteInvalideException("Choisissez au moins deux annonces distinctes.");
        }
        return ids;
    }

    private static void verifier(List<Annonce> membres, Set<Long> ids, Long donneurId, Lot lot) {
        if (membres.size() != ids.size()) {
            throw new RessourceIntrouvableException("Annonce introuvable.");
        }
        if (membres.stream().anyMatch(a -> !donneurId.equals(a.getDonneur().getId()))) {
            throw new AccesInterditException("Toutes les annonces doivent appartenir au donneur du lot.");
        }
        if (membres.stream().anyMatch(a -> a.getStatut() != StatutAnnonce.DISPONIBLE
                || (a.getLot() != null && !a.getLot().equals(lot)))) {
            throw new ConflitMetierException("Une annonce est indisponible ou appartient déjà à un autre lot.");
        }
    }

    private static void rattacher(Annonce annonce, Lot lot, Instant date) {
        annonce.setLot(lot);
        annonce.setDateModification(date);
    }
}
