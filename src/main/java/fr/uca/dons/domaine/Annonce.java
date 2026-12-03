package fr.uca.dons.domaine;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
public class Annonce {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String titre;

    @Column(nullable = false, columnDefinition = "text")
    private String description;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 32)
    private EtatObjet etatObjet;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 32)
    private StatutAnnonce statut;

    @Column(nullable = false)
    private Instant datePublication;

    @Column(nullable = false)
    private Instant dateModification;

    @Column(nullable = false)
    private String zoneGeographique;

    @Column(nullable = false)
    private boolean mainPropre;

    @Column(nullable = false)
    private boolean envoiPossible;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "donneur_id", nullable = false)
    private Utilisateur donneur;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lot_id")
    private Lot lot;

    @ElementCollection
    @CollectionTable(name = "annonce_mot_cle", joinColumns = @JoinColumn(name = "annonce_id"))
    @Column(name = "mot_cle", nullable = false)
    private Set<String> motsCles = new LinkedHashSet<>();

    @Version
    @Column(nullable = false)
    private Long version;

    public Long getId() {
        return id;
    }

    public String getTitre() {
        return titre;
    }

    public void setTitre(String titre) {
        this.titre = titre;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public EtatObjet getEtatObjet() {
        return etatObjet;
    }

    public void setEtatObjet(EtatObjet etatObjet) {
        this.etatObjet = etatObjet;
    }

    public StatutAnnonce getStatut() {
        return statut;
    }

    public void setStatut(StatutAnnonce statut) {
        this.statut = statut;
    }

    public Instant getDatePublication() {
        return datePublication;
    }

    public void setDatePublication(Instant datePublication) {
        this.datePublication = datePublication;
    }

    public Instant getDateModification() {
        return dateModification;
    }

    public void setDateModification(Instant dateModification) {
        this.dateModification = dateModification;
    }

    public String getZoneGeographique() {
        return zoneGeographique;
    }

    public void setZoneGeographique(String zoneGeographique) {
        this.zoneGeographique = zoneGeographique;
    }

    public boolean isMainPropre() {
        return mainPropre;
    }

    public void setMainPropre(boolean mainPropre) {
        this.mainPropre = mainPropre;
    }

    public boolean isEnvoiPossible() {
        return envoiPossible;
    }

    public void setEnvoiPossible(boolean envoiPossible) {
        this.envoiPossible = envoiPossible;
    }

    public Utilisateur getDonneur() {
        return donneur;
    }

    public void setDonneur(Utilisateur donneur) {
        this.donneur = donneur;
    }

    public Lot getLot() {
        return lot;
    }

    public void setLot(Lot lot) {
        this.lot = lot;
    }

    public Set<String> getMotsCles() {
        return motsCles;
    }

    public Long getVersion() {
        return version;
    }
}
