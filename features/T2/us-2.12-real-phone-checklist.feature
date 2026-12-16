@T2 @US-2.12 @manual
Feature: US-2.12 Checklist on a real phone
  As the admin
  I want to try T2 on my own phone
  So that annotating feels right with my fingers

  @approved
  Scenario: Select and highlight with the finger
    When I select a sentence with a long press and drag the handles
    Then I can highlight it in each of the five colours

  @approved
  Scenario: Annotate a long study session
    When I add 20 highlights and 5 notes to a PDF with text
    And I close and reopen Leggio
    Then all of them are there and the export contains all of them

  @approved
  Scenario: Themes at night
    When I read with the dark theme in a dark room
    Then no part of the reader flashes white when turning pages
