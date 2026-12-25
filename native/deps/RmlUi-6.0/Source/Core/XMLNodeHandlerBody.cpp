/*
 * This source file is part of RmlUi, the HTML/CSS Interface Middleware
 *
 * For the latest information, see http://github.com/mikke89/RmlUi
 *
 * Copyright (c) 2008-2010 CodePoint Ltd, Shift Technology Ltd
 * Copyright (c) 2019-2023 The RmlUi Team, and contributors
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 *
 */

#include "XMLNodeHandlerBody.h"
#include "../../Include/RmlUi/Core/ElementDocument.h"
#include "../../Include/RmlUi/Core/Factory.h"
#include "../../Include/RmlUi/Core/XMLParser.h"
#include "DataModel.h"
#include "XMLParseTools.h"

namespace Rml {

XMLNodeHandlerBody::XMLNodeHandlerBody() {}

XMLNodeHandlerBody::~XMLNodeHandlerBody() {}

Element* XMLNodeHandlerBody::ElementStart(XMLParser* parser, const String& /*name*/, const XMLAttributes& attributes)
{
        Element* element = parser->GetParseFrame()->element;

        // Apply any attributes to the document, but only if the current element is the root of the current document,
        // which should only hold for body elements, but not for inline injected templates.
        ElementDocument* document = parser->GetParseFrame()->element->GetOwnerDocument();
        if (document && document == element)
        {
                for (auto& pair : attributes)
                {
                        Variant* attribute = document->GetAttribute(pair.first);
                        if (attribute && *attribute != pair.second && pair.first != "template")
                        {
                                Log::Message(Log::LT_WARNING, "Overriding attribute '%s' in element %s during template injection.", pair.first.c_str(),
                                        element->GetAddress().c_str());
                        }
                }

                document->SetAttributes(attributes);

                // STRATA R22 / STAGE-3A VENDORED FIX (data-for inside <body data-model="...">):
                // upstream RmlUi 6.0 attaches the document root's declared data model only
                // AFTER parsing (Context::LoadDocument -> root->AppendChild -> SetParent),
                // so every structural data view (data-for) in the body content submitted its
                // raw inner RML while the elements still had NO data model - the view was
                // silently canceled and the loop never expanded (the raw content is gone by
                // the time the post-parse SetDataModel descent runs; upstream's own samples
                // dodge this by wrapping content in nested <panel data-model=...> elements).
                // Attach the model HERE so descendants parse with a live model. The later
                // AppendChild re-attach is idempotent (same model -> early return).
                const String model_name = Get<String>(attributes, "data-model", "");
                if (!model_name.empty() && document->GetDataModel() == nullptr)
                        Element::AttachDocumentDataModel(document, model_name);
        }

        // Check for and apply any template
        String template_name = Get<String>(attributes, "template", "");
        if (!template_name.empty())
        {
                element = XMLParseTools::ParseTemplate(element, template_name);
        }

        // Tell the parser to use the element handler for all children
        parser->PushDefaultHandler();

        return element;
}

bool XMLNodeHandlerBody::ElementEnd(XMLParser* /*parser*/, const String& /*name*/)
{
        return true;
}

bool XMLNodeHandlerBody::ElementData(XMLParser* parser, const String& data, XMLDataType /*type*/)
{
        return Factory::InstanceElementText(parser->GetParseFrame()->element, data);
}

} // namespace Rml
