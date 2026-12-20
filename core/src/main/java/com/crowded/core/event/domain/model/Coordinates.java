package com.crowded.core.event.domain.model;

import com.crowded.core.shared.domain.exception.RuleViolationException;

/** A point on the map, in degrees (WGS 84). */
public record Coordinates(double latitude, double longitude) {

  /**
   * @throws RuleViolationException when the latitude is outside [-90, 90] or the longitude outside
   *     [-180, 180]
   */
  public Coordinates {
    if (latitude < -90 || latitude > 90 || longitude < -180 || longitude > 180) {
      throw new RuleViolationException(
          "COORDINATES_OUT_OF_RANGE",
          "The latitude must be between -90 and 90, and the longitude between -180 and 180.");
    }
  }

  private static final double EARTH_RADIUS_METERS = 6_371_000;

  // Three decimals of a degree are about 110 m.
  private static final double APPROXIMATE_STEPS_PER_DEGREE = 1_000;

  /** This point rounded to about a hundred metres, all a participant's location is used for. */
  public Coordinates approximate() {
    return new Coordinates(round(latitude), round(longitude));
  }

  private static double round(double degrees) {
    return Math.round(degrees * APPROXIMATE_STEPS_PER_DEGREE) / APPROXIMATE_STEPS_PER_DEGREE;
  }

  /** The distance over the Earth's surface to {@code other}, in meters (haversine). */
  double metersTo(Coordinates other) {
    double dLat = Math.toRadians(other.latitude - latitude);
    double dLon = Math.toRadians(other.longitude - longitude);
    double a =
        Math.pow(Math.sin(dLat / 2), 2)
            + Math.cos(Math.toRadians(latitude))
                * Math.cos(Math.toRadians(other.latitude))
                * Math.pow(Math.sin(dLon / 2), 2);
    return 2 * EARTH_RADIUS_METERS * Math.asin(Math.min(1, Math.sqrt(a)));
  }

  /**
   * The coordinates of {@code latitude} and {@code longitude}, or null when both are null.
   *
   * @throws RuleViolationException when only one of them is given
   */
  public static Coordinates ofNullable(Double latitude, Double longitude) {
    if (latitude == null && longitude == null) {
      return null;
    }
    if (latitude == null || longitude == null) {
      throw new RuleViolationException(
          "COORDINATES_INCOMPLETE", "Send both latitude and longitude, or neither.");
    }
    return new Coordinates(latitude, longitude);
  }
}
