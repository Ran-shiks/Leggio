@T4 @US-4.03
Feature: US-4.03 Guests read and annotate on their own
  As a guest
  I want my own reading position and my own notes
  So that I do not disturb the admin or other guests

  Background:
    Given the shelf "Novels" with "Emma" is shared with the guests "Marco" and "Giulia"
    And the admin is reading "Emma" at 60% with a highlight on "It is a truth"

  @web @approved
  Scenario: A guest starts from the beginning
    When "Marco" opens "Emma"
    Then "Emma" opens at the beginning for him

  @server @approved
  Scenario: A guest's position is separate
    Given "Marco" read "Emma" up to 20%
    Then the admin's position in "Emma" is still 60%
    And "Giulia" has no position in "Emma"

  @web @approved
  Scenario: A guest does not see the admin's annotations
    When "Marco" opens "Emma" at the page with "It is a truth"
    Then the text "It is a truth" is not highlighted for him

  @server @approved
  Scenario: Guests do not see each other's annotations
    Given "Marco" highlighted "Emma Woodhouse, handsome" with colour 2
    When "Giulia" asks for her annotations in "Emma"
    Then the list is empty

  @server @approved
  Scenario: A guest can edit and delete only his own annotations
    Given "Marco" highlighted "Emma Woodhouse, handsome" with colour 2
    When "Marco" deletes that highlight
    Then it is deleted
    When "Marco" tries to change an annotation of the admin through the API
    Then the answer is "not found"

  @server @approved
  Scenario: A guest has his own colour names
    When "Marco" renames colour 1 to "Funny"
    Then the admin's colour 1 keeps its name

  @server @approved
  Scenario: Events reach only the profile they belong to
    Given the admin has "Emma" open in a browser
    When "Marco" highlights text in "Emma"
    Then the admin's browser receives no "annotation.changed" event
