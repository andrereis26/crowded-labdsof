package com.crowded.core.event.api.dto;

import java.util.List;

/**
 * The event's current state an alert draft was written from.
 *
 * @param crowd null when no current crowd level is published
 * @param queues the queue points with a current waiting time, in order
 * @param openIncidents the incidents not resolved yet, the oldest first
 */
public record AlertFactsResponse(
    CrowdResponse crowd, List<QueueTimeResponse> queues, List<OpenIncidentResponse> openIncidents) {

  public AlertFactsResponse {
    queues = List.copyOf(queues);
    openIncidents = List.copyOf(openIncidents);
  }
}
