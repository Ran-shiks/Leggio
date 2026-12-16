@T4 @US-4.08 @manual
Feature: US-4.08 Checklist with a real guest
  As the admin
  I want to try T4 with a friend's device
  So that I see exactly what a guest sees

  @approved
  Scenario: A friend enters as guest
    Given a friend's phone or laptop is on my Wi-Fi
    When the friend enters with the code and I approve them as guest
    Then they see only the shelves I share and can read and highlight

  @approved
  Scenario: The friend's notes next to mine
    When I turn on "Show notes of" my friend on a shared book
    Then I see their highlights faded and cannot change them
