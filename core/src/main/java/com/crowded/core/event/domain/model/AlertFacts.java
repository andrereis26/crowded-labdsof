package com.crowded.core.event.domain.model;

import java.util.List;

/**
 * The event's state an alert draft may use, all of it still current: the AI receives these facts
 * and nothing else about the event, and the member sees them next to the draft.
 *
 * @param crowd null when no current crowd level is published
 * @param queues the queue points with a current waiting time, in order
 * @param openIncidents the incidents not resolved yet, the oldest first
 */
public record AlertFacts(
    CrowdStatus crowd, List<QueuePoint> queues, List<OpenIncident> openIncidents) {

  public AlertFacts {
    queues = queues == null ? List.of() : List.copyOf(queues);
    openIncidents = openIncidents == null ? List.of() : List.copyOf(openIncidents);
  }
}
