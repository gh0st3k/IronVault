package ghostek.ironvault.card;

// A card with its version, for the ETag. The version stays out of the response, whose JSON the web app reads.
// T is the response of the version asked for: CardResponse in 1.0, CardV2Response in 2.0, with the same ETag
public record VersionedCard<T>(T card, Long version) {
}
