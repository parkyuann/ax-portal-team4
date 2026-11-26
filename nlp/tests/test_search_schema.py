import unittest
from types import SimpleNamespace
from ask_lab.search_schema import edition_clause


class SearchSchemaTests(unittest.TestCase):
    def db(self, value):
        return SimpleNamespace(execute=lambda sql:SimpleNamespace(fetchone=lambda:value))

    def test_current_dev_v5_has_no_optional_edition_tables(self):
        self.assertEqual(edition_clause(self.db((None,None))), '')

    def test_full_edition_schema_keeps_current_business_and_effective_date_guard(self):
        sql=edition_clause(self.db(('document_family_members','document_families')))
        self.assertIn('f.business_id=d.business_id',sql)
        self.assertIn('newer.effective_date<=',sql)
        self.assertIn('ORDER BY newer.effective_date DESC,newer.id DESC',sql)

    def test_partial_optional_migration_fails_instead_of_widening_scope(self):
        for schemas in [(None,'document_families'),('document_family_members',None)]:
            with self.subTest(schemas=schemas),self.assertRaisesRegex(RuntimeError,'Incomplete'):
                edition_clause(self.db(schemas))

if __name__=='__main__':unittest.main()
