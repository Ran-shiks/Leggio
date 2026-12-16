@T4 @US-4.05
Feature: US-4.05 Guests cannot delete or manage anything
  As the admin
  I want guests to have only the basic reading features
  So that nobody else can delete or change my library

  Background:
    Given "Marco" is a guest connected from a browser
    And the shelf "Novels" with "Emma" is shared with him

  @web @approved
  Scenario: A guest sees no management features
    When "Marco" uses the browser
    Then he sees no option to delete books, manage shelves, edit book details, manage devices or guests, back up, or change server settings

  @server @approved
  Scenario Outline: The server refuses management requests from a guest
    When "Marco" sends the request "<request>"
    Then the answer is "forbidden"

    Examples:
      | request                       |
      | DELETE /books/{Emma}          |
      | PATCH /books/{Emma}           |
      | POST /shelves                 |
      | DELETE /shelves/{Novels}      |
      | GET /devices                  |
      | PATCH /profiles/{Marco}       |
      | PUT /settings/server          |
      | POST /server/stop             |
      | GET /backup                   |
      | PUT /books/{Emma}/overlays    |
