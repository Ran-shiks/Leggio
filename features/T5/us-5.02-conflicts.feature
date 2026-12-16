@T5 @US-5.02
Feature: US-5.02 When two devices change the same thing, the latest wins
  As the admin
  I want a simple and predictable rule for conflicts
  So that I know which version I will find

  @domain @approved
  Scenario: The most recent change of a note wins
    Given the note of a highlight was changed to "A" on the phone at 10:00
    And the same note was changed to "B" offline in the browser at 10:05
    When the browser syncs at 10:20
    Then the note is "B"

  @domain @approved
  Scenario: An older offline change does not overwrite a newer one
    Given the note was changed to "B" offline in the browser at 10:05
    And the same note was changed to "C" on the phone at 10:10
    When the browser syncs at 10:20
    Then the note is "C"

  @domain @approved
  Scenario: A deletion is a change like any other
    Given a highlight was deleted on the phone at 10:10
    And the same highlight was recoloured offline in the browser at 10:05
    When the browser syncs at 10:20
    Then the highlight stays deleted

  @domain @approved
  Scenario: A wrong PC clock is corrected
    Given the browser's clock is 10 minutes behind the phone
    And the server has measured that difference from the heartbeats
    When the browser syncs a change it timed at 10:00 by its own clock
    Then the server treats the change as made at 10:10
