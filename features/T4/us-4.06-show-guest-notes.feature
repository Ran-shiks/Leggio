@T4 @US-4.06
Feature: US-4.06 The admin can show a guest's notes
  As the admin
  I want to see, book by book, the notes of a guest
  So that we can study the same book together

  Background:
    Given the shelf "Novels" with "Emma" is shared with the guest "Marco"
    And "Marco" highlighted "Emma Woodhouse, handsome" with colour 2 and the note "Irony"

  @web @approved
  Scenario: Turn on "Show notes of Marco"
    When I open "Emma" as the admin and turn on "Show notes of Marco"
    Then the text "Emma Woodhouse, handsome" shows Marco's highlight with faded colours
    And the annotations panel lists Marco's note "Irony" under his name

  @web @approved
  Scenario: A guest's annotations are read-only for the admin
    Given "Show notes of Marco" is on for "Emma"
    When I tap Marco's highlight
    Then I can read the note but not change or delete it

  @server @approved
  Scenario: The choice is per book
    Given "Show notes of Marco" is on for "Emma"
    When I open "Persuasion" which Marco has also annotated
    Then Marco's annotations are not shown

  @web @approved
  Scenario: New notes of the guest appear while the overlay is on
    Given "Show notes of Marco" is on and "Emma" is open as the admin
    When "Marco" adds a highlight
    Then the admin sees it within 2 seconds

  @server @approved
  Scenario: Guests never see the admin's notes
    Given the admin has highlights in "Emma"
    Then no request of "Marco" returns them
